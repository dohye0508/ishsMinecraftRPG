package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * Per-round supply limits of school quests: when a quest opens, how long a team waits between
 * completions, and how many times a team or a player may complete it in one round. Counts belong to
 * one round and are forgotten when the next one starts, so a reset never carries them over.
 */
public final class SchoolSupply {
    /**
     * A quest's {@code limit} in festival-quests.yml. Zero means no limit for every field.
     *
     * @param opensAtMinute minutes after the round starts before the quest can be completed
     * @param teamCooldownSeconds seconds a team waits after completing it before the next completion
     * @param perTeam completions allowed for one team in one round
     * @param perPlayer completions allowed for one player in one round
     * @param perMatch completions allowed for everyone together in one round
     */
    public record Limit(int opensAtMinute, int teamCooldownSeconds, int perTeam, int perPlayer, int perMatch) {
        public static final Limit NONE = new Limit(0, 0, 0, 0);
        private static final Set<String> KEYS =
                Set.of("opens-at-minute", "team-cooldown-seconds", "per-team", "per-player", "per-match");

        public Limit(int opensAtMinute, int teamCooldownSeconds, int perTeam, int perPlayer) {
            this(opensAtMinute, teamCooldownSeconds, perTeam, perPlayer, 0);
        }

        public boolean none() {
            return equals(NONE);
        }

        /**
         * Reads {@code quests.<id>.limit}; a missing section or field has no limit. Only the server's
         * own file counts, so deleting a limit there removes it instead of bringing the bundled one back.
         */
        static Limit read(ConfigurationSection quest, String id) {
            if (!quest.contains("limit", true)) return NONE;
            if (!quest.isConfigurationSection("limit"))
                throw new IllegalArgumentException(
                        "quests." + id + ".limit 는 {per-team: 3, team-cooldown-seconds: 120} 처럼 적습니다");
            ConfigurationSection written = quest.getConfigurationSection("limit");
            ConfigurationSection s = new MemoryConfiguration();
            for (String key : written.getKeys(false)) {
                if (!KEYS.contains(key))
                    throw new IllegalArgumentException(
                            "quests." + id + ".limit." + key + " 는 알 수 없는 항목입니다 (가능: " + new TreeSet<>(KEYS) + ")");
                s.set(key, written.get(key));
            }
            String at = "quests." + id + ".limit.";
            return new Limit(
                    SiegeAbility.whole(s, "opens-at-minute", 0, 24 * 60, at),
                    SiegeAbility.whole(s, "team-cooldown-seconds", 0, 3600, at),
                    SiegeAbility.whole(s, "per-team", 0, 10_000, at),
                    SiegeAbility.whole(s, "per-player", 0, 10_000, at),
                    SiegeAbility.whole(s, "per-match", 0, 10_000, at));
        }
    }

    /** Why a completion is not allowed right now. */
    public enum Block {
        /** The round has not run long enough; {@code waitMillis} until it opens. */
        NOT_OPEN,
        /** The team completed it recently; {@code waitMillis} until the next one. */
        TEAM_COOLDOWN,
        /** Everyone together used all of this round's {@code perMatch}. */
        MATCH_CAP,
        /** The team used all of this round's {@code perTeam}. */
        TEAM_CAP,
        /** The player used all of this round's {@code perPlayer}. */
        PLAYER_CAP
    }

    /** {@code block} is null when the completion is allowed. */
    public record Check(Block block, long waitMillis, int teamUsed, int playerUsed) {
        public boolean allowed() {
            return block == null;
        }
    }

    private final Path file;
    private final Object ioLock = new Object();
    private final AtomicLong seq = new AtomicLong();
    private long writtenSeq = -1;
    private volatile boolean asyncSaves;
    private volatile Logger asyncLogger;
    private ExecutorService saveExecutor;
    private final AtomicReference<Snapshot> pendingSnapshot = new AtomicReference<>();
    private final AtomicBoolean saveScheduled = new AtomicBoolean();
    /** The round these counts belong to; counts of any other round are ignored. */
    private int round;
    /** When the round started, in epoch milliseconds; 0 while no round has started. */
    private long startedAt;
    private Map<String, Map<String, Integer>> teamCount = new HashMap<>();
    private Map<String, Map<String, Long>> teamLast = new HashMap<>();
    private Map<UUID, Map<String, Integer>> playerCount = new HashMap<>();
    /** Completions whose reward was already picked up, for quests that hand it over later ({@link Lure}). */
    private Map<String, Map<String, Integer>> teamClaimed = new HashMap<>();

    private record Snapshot(
            long seq,
            int round,
            long startedAt,
            Map<String, Map<String, Integer>> teamCount,
            Map<String, Map<String, Long>> teamLast,
            Map<UUID, Map<String, Integer>> playerCount,
            Map<String, Map<String, Integer>> teamClaimed) {}

    public SchoolSupply(Path file) {
        this.file = file;
    }

    public synchronized void enableAsyncSaves(Logger logger) {
        this.asyncLogger = logger;
        if (saveExecutor == null) {
            saveExecutor =
                    Executors.newSingleThreadExecutor(
                            r -> {
                                Thread t = new Thread(r, "ishsrpg-school-supply-io");
                                t.setDaemon(true);
                                return t;
                            });
        }
        this.asyncSaves = true;
    }

    void flush() {
        synchronized (ioLock) {
            Snapshot snap = pendingSnapshot.getAndSet(null);
            if (snap != null && snap.seq() > writtenSeq) {
                writeSnapshot(file, snap);
                writtenSeq = snap.seq();
            }
        }
    }

    public void flushAndClose() {
        ExecutorService exec;
        synchronized (this) {
            asyncSaves = false;
            exec = saveExecutor;
            saveExecutor = null;
        }
        if (exec != null) {
            exec.shutdown();
            try {
                exec.awaitTermination(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        try {
            flush();
        } catch (RuntimeException e) {
            if (asyncLogger != null) asyncLogger.warning("학교 자원 기록을 종료 시 저장하지 못했습니다: " + e.getMessage());
        }
    }

    public void load() throws IOException {
        if (!Files.exists(file)) return;
        YamlConfiguration yaml = new YamlConfiguration();
        try {
            yaml.load(file.toFile());
        } catch (Exception e) {
            throw new IOException("학교 자원 기록을 읽을 수 없습니다: " + e.getMessage(), e);
        }
        round = yaml.getInt("round", 0);
        startedAt = Math.max(0, yaml.getLong("started-at", 0));
        ConfigurationSection teams = yaml.getConfigurationSection("teams");
        if (teams != null)
            for (String team : teams.getKeys(false)) {
                ConfigurationSection quests = teams.getConfigurationSection(team);
                if (quests == null) continue;
                for (String quest : quests.getKeys(false)) {
                    int count = quests.getInt(quest + ".count", 0);
                    long last = quests.getLong(quest + ".last", 0);
                    if (count > 0) teamCount.computeIfAbsent(team, k -> new HashMap<>()).put(quest, count);
                    if (last > 0) teamLast.computeIfAbsent(team, k -> new HashMap<>()).put(quest, last);
                    int claimed = quests.getInt(quest + ".claimed", 0);
                    if (claimed > 0) teamClaimed.computeIfAbsent(team, k -> new HashMap<>()).put(quest, claimed);
                }
            }
        ConfigurationSection players = yaml.getConfigurationSection("players");
        if (players != null)
            for (String id : players.getKeys(false)) {
                ConfigurationSection quests = players.getConfigurationSection(id);
                if (quests == null) continue;
                UUID uuid;
                try {
                    uuid = UUID.fromString(id);
                } catch (IllegalArgumentException e) {
                    continue;
                }
                for (String quest : quests.getKeys(false)) {
                    int count = quests.getInt(quest, 0);
                    if (count > 0) playerCount.computeIfAbsent(uuid, k -> new HashMap<>()).put(quest, count);
                }
            }
    }

    /** The round these counts belong to. */
    public int round() {
        return round;
    }

    /** When the current round started, or 0 when unknown. */
    public long startedAt() {
        return startedAt;
    }

    /**
     * Makes these counts belong to {@code matchRound}. Counts saved for another round are dropped,
     * and a round already under way when this was first used opens its quests from {@code now}.
     */
    public void follow(int matchRound, boolean running, long now) {
        if (round == matchRound && (startedAt > 0 || !running)) return;
        if (round != matchRound) clearCounts();
        round = matchRound;
        startedAt = running ? now : 0;
        if (asyncSaves) enqueueSnapshot(snapshot());
        else writeSync(snapshot()); // On failure the state is already in memory.
    }

    /** A round starts now: every quest opens and counts from zero. */
    public void begin(int matchRound, long now) {
        clearCounts();
        round = matchRound;
        startedAt = now;
        writeSync(snapshot()); // On failure the new round is already in memory.
    }

    /**
     * Forgets everything; the next round starts with nothing used. The counts are cleared before
     * saving, so even if saving fails this round's counts are gone, and after a restart counts saved
     * for an older round are dropped by {@link #follow}.
     */
    public void reset(int nextRound) {
        clearCounts();
        round = nextRound;
        startedAt = 0;
        writeSync(snapshot());
    }

    private void clearCounts() {
        teamCount = new HashMap<>();
        teamLast = new HashMap<>();
        playerCount = new HashMap<>();
        teamClaimed = new HashMap<>();
    }

    public int teamUsed(String team, String quest) {
        return teamCount.getOrDefault(team, Map.of()).getOrDefault(quest, 0);
    }

    /** Completions of {@code quest} by every team together. */
    public int matchUsed(String quest) {
        return teamCount.values().stream().mapToInt(quests -> quests.getOrDefault(quest, 0)).sum();
    }

    public int playerUsed(UUID player, String quest) {
        return playerCount.getOrDefault(player, Map.of()).getOrDefault(quest, 0);
    }

    /** Completions {@code team} has paid for without picking up the reward yet. */
    public int unclaimed(String team, String quest) {
        return Math.max(0, teamUsed(team, quest) - teamClaimed.getOrDefault(team, Map.of()).getOrDefault(quest, 0));
    }

    /** Marks one reward as picked up. Like {@link #record}, call it before handing the reward over. */
    public void claim(String quest, String team) {
        if (unclaimed(team, quest) < 1) throw new IllegalStateException("받을 보상이 없습니다: " + quest);
        var claimed = deepCopy(teamClaimed);
        claimed.computeIfAbsent(team, k -> new HashMap<>()).merge(quest, 1, Integer::sum);
        if (asyncSaves) {
            teamClaimed = claimed;
            enqueueSnapshot(snapshot());
        } else {
            writeSync(new Snapshot(seq.incrementAndGet(), round, startedAt,
                    copyMap(teamCount), copyMap(teamLast), copyMap(playerCount), copyMap(claimed)));
            teamClaimed = claimed;
        }
    }

    /** Seconds since the round started, or -1 before it starts. */
    public long elapsedSeconds(long now) {
        return startedAt <= 0 ? -1 : Math.max(0, (now - startedAt) / 1000);
    }

    /** Whether {@code player} of {@code team} may complete {@code quest} at {@code now}. */
    public Check check(String quest, Limit limit, String team, UUID player, long now) {
        int teamUsed = teamUsed(team, quest), playerUsed = playerUsed(player, quest);
        // First, so nobody waits for an opening time or a cooldown on something already gone.
        if (limit.perMatch() > 0 && matchUsed(quest) >= limit.perMatch())
            return new Check(Block.MATCH_CAP, 0, teamUsed, playerUsed);
        if (limit.opensAtMinute() > 0) {
            long opens = startedAt + limit.opensAtMinute() * 60_000L;
            if (startedAt <= 0) return new Check(Block.NOT_OPEN, limit.opensAtMinute() * 60_000L, teamUsed, playerUsed);
            if (now < opens) return new Check(Block.NOT_OPEN, opens - now, teamUsed, playerUsed);
        }
        if (limit.perTeam() > 0 && teamUsed >= limit.perTeam())
            return new Check(Block.TEAM_CAP, 0, teamUsed, playerUsed);
        if (limit.perPlayer() > 0 && playerUsed >= limit.perPlayer())
            return new Check(Block.PLAYER_CAP, 0, teamUsed, playerUsed);
        if (limit.teamCooldownSeconds() > 0) {
            long last = teamLast.getOrDefault(team, Map.of()).getOrDefault(quest, 0L);
            long ready = last + limit.teamCooldownSeconds() * 1000L;
            if (last > 0 && now < ready) return new Check(Block.TEAM_COOLDOWN, ready - now, teamUsed, playerUsed);
        }
        return new Check(null, 0, teamUsed, playerUsed);
    }

    /**
     * Counts one completion. Call only after {@link #check} allowed it, and before handing out the
     * reward: in sync mode the count is saved first; in async mode it takes effect immediately and
     * is coalesced onto the background I/O thread.
     */
    public void record(String quest, String team, UUID player, long now) {
        var counts = deepCopy(teamCount);
        var lasts = deepCopy(teamLast);
        var players = deepCopy(playerCount);
        counts.computeIfAbsent(team, k -> new HashMap<>()).merge(quest, 1, Integer::sum);
        lasts.computeIfAbsent(team, k -> new HashMap<>()).put(quest, now);
        players.computeIfAbsent(player, k -> new HashMap<>()).merge(quest, 1, Integer::sum);
        if (asyncSaves) {
            teamCount = counts;
            teamLast = lasts;
            playerCount = players;
            enqueueSnapshot(snapshot());
        } else {
            writeSync(new Snapshot(seq.incrementAndGet(), round, startedAt,
                    copyMap(counts), copyMap(lasts), copyMap(players), copyMap(teamClaimed)));
            teamCount = counts;
            teamLast = lasts;
            playerCount = players;
        }
    }

    private Snapshot snapshot() {
        return new Snapshot(
                seq.incrementAndGet(),
                round,
                startedAt,
                copyMap(teamCount),
                copyMap(teamLast),
                copyMap(playerCount),
                copyMap(teamClaimed));
    }

    private void enqueueSnapshot(Snapshot snap) {
        pendingSnapshot.set(snap);
        scheduleDrain();
    }

    private void scheduleDrain() {
        ExecutorService exec = saveExecutor;
        if (exec == null || !saveScheduled.compareAndSet(false, true)) return;
        try {
            exec.execute(() -> {
                try {
                    while (true) {
                        Snapshot next = pendingSnapshot.getAndSet(null);
                        if (next == null) break;
                        synchronized (ioLock) {
                            if (next.seq() > writtenSeq) {
                                try {
                                    writeSnapshot(file, next);
                                    writtenSeq = next.seq();
                                } catch (RuntimeException e) {
                                    if (asyncLogger != null) {
                                        asyncLogger.warning("학교 자원 기록을 비동기로 저장하지 못했습니다: " + e.getMessage());
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    saveScheduled.set(false);
                    if (pendingSnapshot.get() != null && saveExecutor != null) {
                        scheduleDrain();
                    }
                }
            });
        } catch (RuntimeException e) {
            saveScheduled.set(false);
            if (asyncLogger != null) {
                asyncLogger.warning("학교 자원 기록 비동기 저장을 예약하지 못했습니다: " + e.getMessage());
            }
        }
    }

    private void writeSync(Snapshot snap) {
        synchronized (ioLock) {
            writeSnapshot(file, snap);
            writtenSeq = snap.seq();
            pendingSnapshot.updateAndGet(cur -> cur != null && cur.seq() <= snap.seq() ? null : cur);
        }
    }

    private static <K, V> Map<K, Map<String, V>> deepCopy(Map<K, Map<String, V>> from) {
        Map<K, Map<String, V>> out = new HashMap<>();
        from.forEach((k, v) -> out.put(k, new HashMap<>(v)));
        return out;
    }

    private static <K, V> Map<K, Map<String, V>> copyMap(Map<K, Map<String, V>> from) {
        Map<K, Map<String, V>> out = new HashMap<>();
        from.forEach((k, v) -> out.put(k, Map.copyOf(v)));
        return Map.copyOf(out);
    }

    private static void writeSnapshot(Path file, Snapshot snap) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("round", snap.round());
        if (snap.startedAt() > 0) yaml.set("started-at", snap.startedAt());
        snap.teamCount().forEach((team, quests) -> quests.forEach((quest, n) -> yaml.set("teams." + team + "." + quest + ".count", n)));
        snap.teamLast().forEach((team, quests) -> quests.forEach((quest, at) -> yaml.set("teams." + team + "." + quest + ".last", at)));
        snap.teamClaimed().forEach((team, quests) -> quests.forEach((quest, n) -> yaml.set("teams." + team + "." + quest + ".claimed", n)));
        snap.playerCount().forEach((id, quests) -> quests.forEach((quest, n) -> yaml.set("players." + id + "." + quest, n)));
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            yaml.save(temp.toFile());
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("학교 자원 기록을 저장할 수 없습니다", e);
        }
    }
}
