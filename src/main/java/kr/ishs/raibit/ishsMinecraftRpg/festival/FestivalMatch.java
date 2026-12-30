package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.configuration.ConfigurationSection;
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
import java.util.function.Consumer;
import java.util.logging.Logger;

/** All match transitions run on the server thread. Publish a new snapshot only after saving it. */
public final class FestivalMatch {
    public static final List<String> TEAMS =
            List.of("WIN", "QUASAR", "TNT", "PLUTONIUM", "LOGIC", "LOTTOL");

    public enum Phase {
        WAITING,
        RUNNING,
        FINISHED
    }

    /** One club's place when a round ends, or right now. Tied clubs share a rank. A club nobody joined has 0 members. */
    public record Standing(
            String team, int rank, int members, boolean alive, int hp, int conquered, String conqueredBy) {}

    record Contribution(long damage, long repaired, int conquests) {
        static final Contribution NONE = new Contribution(0, 0, 0);

        long total() {
            return damage + repaired;
        }

        Contribution plus(Contribution other) {
            return new Contribution(damage + other.damage, repaired + other.repaired, conquests + other.conquests);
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
    private Phase phase = Phase.WAITING;
    /** Clubs ranked first when the round finished; several on a tie. */
    private List<String> winners = List.of();
    /** When a running round ends on time, in epoch milliseconds; 0 for no time limit. */
    private long endsAt;
    /** When the running round started, in epoch milliseconds; 0 when unknown (rounds saved before it was recorded). */
    private long startedAt;
    /** Counts rounds on this server; a reset starts the next one. */
    private int round = 1;
    /** Whether the finished round's ceremony and club points have been handed out. */
    private boolean awarded;
    /** Members of an earlier round whose festival items are cleared when they next join. */
    private Set<UUID> wipe = new HashSet<>();
    private Map<String, Object> layout = Map.of();
    private Map<String, Integer> health = new LinkedHashMap<>();
    private Map<String, String> conquests = new LinkedHashMap<>();
    private Map<UUID, String> teams = new HashMap<>();
    private Map<UUID, Contribution> contributions = new HashMap<>();
    private Set<UUID> out = new HashSet<>();
    private Map<UUID, Long> offlineCombatUntil = new HashMap<>();
    /** Base health the round started with; 0 for rounds saved before it was recorded. */
    private int maxHealth;

    private record Snapshot(
            long seq,
            Phase phase,
            List<String> winners,
            long endsAt,
            long startedAt,
            int round,
            boolean awarded,
            List<String> wipe,
            int maxHealth,
            Map<String, Object> layout,
            Map<String, Integer> health,
            Map<String, String> conquests,
            Map<UUID, String> teams,
            Map<UUID, Contribution> contributions,
            List<String> eliminated,
            Map<UUID, Long> offlineCombatUntil) {}

    public FestivalMatch(Path file) {
        this.file = file;
    }

    public synchronized void enableAsyncSaves(Logger logger) {
        this.asyncLogger = logger;
        if (saveExecutor == null) {
            saveExecutor =
                    Executors.newSingleThreadExecutor(
                            r -> {
                                Thread t = new Thread(r, "ishsrpg-festival-match-io");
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
            if (asyncLogger != null) asyncLogger.warning("축제 경기 상태를 종료 시 저장하지 못했습니다: " + e.getMessage());
        }
    }

    public void load() throws Exception {
        if (!Files.exists(file)) return;
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file.toFile());
        if (yaml.getInt("format") != 1) throw new IOException("알 수 없는 경기 기록 형식");
        phase = Phase.valueOf(Objects.requireNonNull(yaml.getString("phase")));
        if (yaml.isList("winners")) winners = List.copyOf(yaml.getStringList("winners"));
        else if (!yaml.getString("winner", "").isEmpty()) winners = List.of(yaml.getString("winner"));
        maxHealth = Math.max(0, yaml.getInt("max-health", 0));
        endsAt = Math.max(0, yaml.getLong("ends-at", 0));
        startedAt = Math.max(0, yaml.getLong("started-at", 0));
        round = Math.max(1, yaml.getInt("round", 1));
        // Rounds saved before the ceremony existed were already announced.
        awarded = yaml.getBoolean("awarded", phase == Phase.FINISHED);
        for (String id : yaml.getStringList("wipe")) wipe.add(UUID.fromString(id));
        ConfigurationSection savedLayout = yaml.getConfigurationSection("arena-layout");
        if (savedLayout != null) layout = FestivalSettings.readLayout(savedLayout);
        for (String team : TEAMS) {
            int hp = yaml.getInt("health." + team, -1);
            if (hp < 0 && phase == Phase.WAITING) continue;
            if (hp < 0) throw new IOException("거점 체력 데이터 누락: " + team);
            health.put(team, hp);
        }
        // Saved in the order the bases fell; the final ranking uses that order.
        ConfigurationSection fallen = yaml.getConfigurationSection("conquests");
        if (fallen != null)
            for (String team : fallen.getKeys(false)) {
                String captor = fallen.getString(team);
                if (!TEAMS.contains(team) || !TEAMS.contains(captor)) throw new IOException("정복 기록 오류");
                conquests.put(team, captor);
            }
        ConfigurationSection members = yaml.getConfigurationSection("members");
        if (members != null)
            for (String id : members.getKeys(false)) {
                String team = members.getString(id);
                if (!TEAMS.contains(team)) throw new IOException("참가 동아리 오류");
                UUID player = UUID.fromString(id);
                teams.put(player, team);
                ConfigurationSection stats = yaml.getConfigurationSection("contributions." + id);
                if (stats != null)
                    contributions.put(
                            player,
                            new Contribution(stats.getLong("damage"), stats.getLong("repaired"), stats.getInt("conquests")));
            }
        for (String id : yaml.getStringList("eliminated")) out.add(UUID.fromString(id));
        ConfigurationSection combat = yaml.getConfigurationSection("offline-combat-until");
        if (combat != null) {
            long now = System.currentTimeMillis();
            for (String key : combat.getKeys(false)) {
                long until = combat.getLong(key);
                UUID id = UUID.fromString(key);
                if (teams.containsKey(id) && until > now) offlineCombatUntil.put(id, until);
            }
        }
        if (!teams.keySet().containsAll(out)
                || (phase == Phase.FINISHED && (winners.isEmpty() || !TEAMS.containsAll(winners))))
            throw new IOException("경기 생존 기록 불일치");
    }

    public Phase phase() {
        return phase;
    }

    public boolean running() {
        return phase == Phase.RUNNING;
    }

    /** The winning clubs, joined with ", " when they tied. */
    public String winner() {
        return String.join(", ", winners);
    }

    public List<String> winners() {
        return winners;
    }

    /** When the running round ends on time, in epoch milliseconds, or 0 without a time limit. */
    public long endsAt() {
        return endsAt;
    }

    public int round() {
        return round;
    }

    /** When the running round started, in epoch milliseconds, or 0 when no round runs or it is unknown. */
    public long startedAt() {
        return running() ? startedAt : 0;
    }

    boolean awarded() {
        return awarded;
    }

    public int hp(String team) {
        return health.getOrDefault(team, 0);
    }

    public String team(UUID player) {
        return teams.get(player);
    }

    /** The round's starting base health, or {@code fallback} for rounds saved before it was recorded. */
    public int maxHealth(int fallback) {
        return maxHealth > 0 ? maxHealth : fallback;
    }

    Contribution contribution(UUID player) {
        return contributions.getOrDefault(player, Contribution.NONE);
    }

    /** Positive scores share a rank on ties. Players without a score are unranked. */
    int contributionRank(UUID player) {
        long score = contribution(player).total();
        if (score == 0) return 0;
        return 1 + (int) contributions.values().stream().filter(c -> c.total() > score).count();
    }

    public String conqueredBy(String team) {
        return conquests.get(team);
    }

    long combatUntil(UUID id) {
        return offlineCombatUntil.getOrDefault(id, 0L);
    }

    void recordOfflineCombat(UUID id, long until) {
        if (playing(id) && until > System.currentTimeMillis() && until > combatUntil(id))
            update(next -> next.offlineCombatUntil.put(id, until));
    }

    public boolean eliminated(UUID player) {
        return out.contains(player);
    }

    public boolean playing(UUID player) {
        return running() && teams.containsKey(player) && !out.contains(player);
    }

    public boolean joinable(String team) {
        return TEAMS.contains(team) && (phase == Phase.WAITING || (running() && hp(team) > 0));
    }

    Map<String, Object> layout() {
        return layout;
    }

    /** Rounds saved before the cap was recorded adopt the configured health once. */
    void rememberMaxHealth(int configured) {
        if (running() && maxHealth == 0 && configured > 0) update(next -> next.maxHealth = configured);
    }

    /** Rounds saved before the start was recorded count from when this server loaded them. */
    void rememberStart(long now) {
        if (running() && startedAt == 0) update(next -> next.startedAt = now);
    }

    void rememberLayout(Map<String, Object> original) {
        if (running() && layout.isEmpty()) update(next -> next.layout = original);
    }

    public boolean start(int maxHealth, Map<UUID, String> present) {
        return start(maxHealth, present, Map.of());
    }

    boolean start(int maxHealth, Map<UUID, String> present, Map<String, Object> original) {
        return start(maxHealth, present, original, 0);
    }

    /** {@code endsAt} is when the round ends on time, in epoch milliseconds; 0 for no time limit. */
    boolean start(int maxHealth, Map<UUID, String> present, Map<String, Object> original, long endsAt) {
        if (phase != Phase.WAITING || maxHealth < 1) return false;
        update(
                next -> {
                    next.phase = Phase.RUNNING;
                    next.endsAt = Math.max(0, endsAt);
                    next.startedAt = System.currentTimeMillis();
                    next.maxHealth = maxHealth;
                    next.layout = original;
                    TEAMS.forEach(team -> next.health.put(team, maxHealth));
                    present.forEach(
                            (id, team) -> {
                                if (TEAMS.contains(team)) next.teams.put(id, team);
                            });
                },
                true);
        return true;
    }

    public boolean enroll(UUID id, String team) {
        if (teams.containsKey(id)) return team.equals(teams.get(id)) && !out.contains(id);
        if (!running() || !joinable(team)) return false;
        update(next -> next.teams.put(id, team));
        return true;
    }

    /** Moves a member who is still in the round to another club that can be joined. What they did so far stays theirs. */
    public boolean move(UUID id, String team) {
        if (!playing(id) || !joinable(team)) return false;
        if (team.equals(teams.get(id))) return true;
        update(
                next -> {
                    next.teams.put(id, team);
                    next.checkWinner();
                });
        return true;
    }

    /** Takes a player out of the running round, so they no longer count for any club. */
    public boolean leave(UUID id) {
        if (!running() || !teams.containsKey(id)) return false;
        update(
                next -> {
                    next.teams.remove(id);
                    next.contributions.remove(id);
                    next.out.remove(id);
                    next.offlineCombatUntil.remove(id);
                    next.checkWinner();
                });
        return true;
    }

    public boolean attack(UUID id, String target, int damage) {
        return attack(id, target, damage, 0, 0);
    }

    /** Damages {@code target}, then heals the attacker's own standing base by {@code heal}, up to {@code maxHealth}. */
    public boolean attack(UUID id, String target, int damage, int heal, int maxHealth) {
        if (!playing(id)
                || !TEAMS.contains(target)
                || target.equals(team(id))
                || hp(target) <= 0
                || damage <= 0) return false;
        update(
                next -> {
                    int dealt = Math.min(next.hp(target), damage);
                    int remaining = next.hp(target) - dealt;
                    next.health.put(target, remaining);
                    String own = next.team(id);
                    int restored = next.restore(own, heal, maxHealth);
                    next.contributions.merge(id, new Contribution(dealt, restored, remaining == 0 ? 1 : 0), Contribution::plus);
                    if (remaining == 0) {
                        next.conquests.put(target, own);
                        next.checkWinner();
                    }
                });
        return true;
    }

    /** A defender restores their own standing base by {@code amount}, up to {@code maxHealth}. */
    public boolean repair(UUID id, int amount, int maxHealth) {
        String own = team(id);
        if (!playing(id) || amount <= 0 || hp(own) <= 0 || hp(own) >= maxHealth) return false;
        update(
                next -> {
                    int restored = next.restore(own, amount, maxHealth);
                    next.contributions.merge(id, new Contribution(0, restored, 0), Contribution::plus);
                });
        return true;
    }

    private int restore(String team, int amount, int maxHealth) {
        int before = hp(team);
        if (amount <= 0 || before <= 0 || before >= maxHealth) return 0;
        int restored = Math.min(amount, maxHealth - before);
        health.put(team, before + restored);
        return restored;
    }

    /** A team stays in the round while its base stands or one of its members has a life left. */
    public boolean alive(String team) {
        if (hp(team) > 0) return true;
        for (var entry : teams.entrySet())
            if (entry.getValue().equals(team) && !out.contains(entry.getKey())) return true;
        return false;
    }

    public boolean death(UUID id) {
        if (!playing(id) || hp(team(id)) > 0) return false;
        update(
                next -> {
                    next.out.add(id);
                    next.checkWinner();
                });
        return true;
    }

    private void checkWinner() {
        Set<String> alive = new HashSet<>();
        health.forEach(
                (team, hp) -> {
                    if (hp > 0) alive.add(team);
                });
        teams.forEach(
                (id, team) -> {
                    if (!out.contains(id)) alive.add(team);
                });
        // One club left wins. The ranking names it, and still names a winner should none be left.
        if (alive.size() <= 1) close();
    }

    private void close() {
        phase = Phase.FINISHED;
        winners = standings().stream().filter(s -> s.rank() == 1).map(Standing::team).toList();
        awarded = false;
    }

    /** Ends a running round now, on time or by an administrator. The best-ranked clubs win. */
    public boolean finish() {
        if (!running()) return false;
        update(FestivalMatch::close, true);
        return true;
    }

    /** Changes when the running round ends on time; 0 removes the time limit. */
    public boolean setEndsAt(long at) {
        if (!running()) return false;
        update(next -> next.endsAt = Math.max(0, at));
        return true;
    }

    void markAwarded() {
        if (phase == Phase.FINISHED && !awarded) update(next -> next.awarded = true);
    }

    /**
     * Clubs from first to last. A club nobody joined ranks below every club that played, however
     * healthy its base. Then clubs still in the round come first, then more base health, then more
     * bases conquered; among fallen bases, the one that held out longer ranks higher. Clubs equal on
     * all of these share a rank.
     */
    public List<Standing> standings() {
        List<String> fell = new ArrayList<>(conquests.keySet());
        List<Standing> rows = new ArrayList<>();
        for (String team : TEAMS) {
            int conquered = (int) conquests.values().stream().filter(team::equals).count();
            int joined = Collections.frequency(teams.values(), team);
            rows.add(new Standing(team, 0, joined, alive(team), hp(team), conquered, conquests.get(team)));
        }
        Comparator<Standing> order =
                (a, b) -> {
                    int c = Boolean.compare(b.members() > 0, a.members() > 0);
                    if (c == 0) c = Boolean.compare(b.alive(), a.alive());
                    if (c == 0) c = Integer.compare(b.hp(), a.hp());
                    if (c == 0) c = Integer.compare(b.conquered(), a.conquered());
                    if (c == 0) c = Integer.compare(fell.indexOf(b.team()), fell.indexOf(a.team()));
                    return c;
                };
        rows.sort(order);
        List<Standing> ranked = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Standing s = rows.get(i);
            int rank = i > 0 && order.compare(rows.get(i - 1), s) == 0 ? ranked.get(i - 1).rank() : i + 1;
            ranked.add(
                    new Standing(
                            s.team(), rank, s.members(), s.alive(), s.hp(), s.conquered(), s.conqueredBy()));
        }
        return List.copyOf(ranked);
    }

    /** Players who were in the round, with their club. */
    public Map<UUID, String> members() {
        return Collections.unmodifiableMap(teams);
    }

    /**
     * Starts over for a new round: waiting, no teams and no time limit. Members of the old round
     * are listed so their festival items are cleared, now or when they next join.
     */
    public void reset() {
        update(
                next -> {
                    next.wipe.addAll(next.teams.keySet());
                    next.phase = Phase.WAITING;
                    next.winners = List.of();
                    next.endsAt = 0;
                    next.startedAt = 0;
                    next.awarded = false;
                    next.round = round + 1;
                    next.maxHealth = 0;
                    next.layout = Map.of();
                    next.health = new LinkedHashMap<>();
                    next.conquests = new LinkedHashMap<>();
                    next.teams = new HashMap<>();
                    next.contributions = new HashMap<>();
                    next.out = new HashSet<>();
                    next.offlineCombatUntil = new HashMap<>();
                },
                true);
    }

    /** Players from earlier rounds whose items are still to be cleared when they join. */
    public int pendingWipes() {
        return wipe.size();
    }

    /** True once for a player listed by {@link #reset}: clear their items from the old round now. */
    public boolean takeWipe(UUID id) {
        return !takeWipes(Set.of(id)).isEmpty();
    }

    /** {@link #takeWipe} for several players at once, saving only once. Returns those to clear now. */
    Set<UUID> takeWipes(Collection<UUID> ids) {
        Set<UUID> due = new HashSet<>(ids);
        due.retainAll(wipe);
        if (!due.isEmpty()) update(next -> next.wipe.removeAll(due));
        return due;
    }

    private void update(Consumer<FestivalMatch> change) {
        update(change, false);
    }

    private void update(Consumer<FestivalMatch> change, boolean forceSync) {
        FestivalMatch next = new FestivalMatch(file);
        next.phase = phase;
        next.winners = winners;
        next.endsAt = endsAt;
        next.startedAt = startedAt;
        next.round = round;
        next.awarded = awarded;
        next.wipe.addAll(wipe);
        next.maxHealth = maxHealth;
        next.layout = layout;
        next.health.putAll(health);
        next.conquests.putAll(conquests);
        next.teams.putAll(teams);
        next.contributions.putAll(contributions);
        next.out.addAll(out);
        long now = System.currentTimeMillis();
        offlineCombatUntil.forEach(
                (id, until) -> {
                    if (until > now) next.offlineCombatUntil.put(id, until);
                });
        change.accept(next);
        Snapshot snap = next.snapshot(seq.incrementAndGet());
        if (!asyncSaves || forceSync) {
            synchronized (ioLock) {
                writeSnapshot(file, snap);
                writtenSeq = snap.seq();
                pendingSnapshot.updateAndGet(cur -> cur != null && cur.seq() <= snap.seq() ? null : cur);
            }
            applyFrom(next);
            return;
        }
        applyFrom(next);
        pendingSnapshot.set(snap);
        scheduleDrain();
    }

    private void applyFrom(FestivalMatch next) {
        phase = next.phase;
        winners = next.winners;
        endsAt = next.endsAt;
        startedAt = next.startedAt;
        round = next.round;
        awarded = next.awarded;
        wipe = next.wipe;
        maxHealth = next.maxHealth;
        layout = next.layout;
        health = next.health;
        conquests = next.conquests;
        teams = next.teams;
        contributions = next.contributions;
        out = next.out;
        offlineCombatUntil = next.offlineCombatUntil;
    }

    private Snapshot snapshot(long version) {
        return new Snapshot(
                version,
                phase,
                List.copyOf(winners),
                endsAt,
                startedAt,
                round,
                awarded,
                wipe.isEmpty() ? List.of() : wipe.stream().map(UUID::toString).sorted().toList(),
                maxHealth,
                layout.isEmpty() ? Map.of() : Map.copyOf(layout),
                health.isEmpty() ? Map.of() : new LinkedHashMap<>(health),
                conquests.isEmpty() ? Map.of() : new LinkedHashMap<>(conquests),
                teams.isEmpty() ? Map.of() : Map.copyOf(teams),
                Map.copyOf(contributions),
                out.isEmpty() ? List.of() : out.stream().map(UUID::toString).sorted().toList(),
                offlineCombatUntil.isEmpty() ? Map.of() : Map.copyOf(offlineCombatUntil));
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
                                        asyncLogger.warning("축제 경기 상태를 비동기로 저장하지 못했습니다: " + e.getMessage());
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
                asyncLogger.warning("축제 경기 상태 비동기 저장을 예약하지 못했습니다: " + e.getMessage());
            }
        }
    }

    private static void writeSnapshot(Path file, Snapshot snap) {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("format", 1);
        yaml.set("phase", snap.phase().name());
        yaml.set("winners", snap.winners());
        yaml.set("round", snap.round());
        if (snap.endsAt() > 0) yaml.set("ends-at", snap.endsAt());
        if (snap.startedAt() > 0) yaml.set("started-at", snap.startedAt());
        if (snap.phase() == Phase.FINISHED) yaml.set("awarded", snap.awarded());
        if (!snap.wipe().isEmpty()) yaml.set("wipe", snap.wipe());
        if (snap.maxHealth() > 0) yaml.set("max-health", snap.maxHealth());
        snap.layout().forEach((path, value) -> yaml.set("arena-layout." + path, value));
        snap.health().forEach((team, hp) -> yaml.set("health." + team, hp));
        snap.conquests().forEach((team, captor) -> yaml.set("conquests." + team, captor));
        snap.teams().forEach((id, team) -> yaml.set("members." + id, team));
        snap.contributions().forEach(
                (id, stats) -> {
                    String path = "contributions." + id + ".";
                    yaml.set(path + "damage", stats.damage());
                    yaml.set(path + "repaired", stats.repaired());
                    yaml.set(path + "conquests", stats.conquests());
                });
        yaml.set("eliminated", snap.eliminated());
        snap.offlineCombatUntil().forEach((id, until) -> yaml.set("offline-combat-until." + id, until));
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try {
            Files.createDirectories(file.getParent());
            yaml.save(temp.toFile());
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.WRITE)) {
                channel.force(true);
            }
            Files.move(
                    temp,
                    file,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IllegalStateException("축제 경기 상태를 저장할 수 없습니다", e);
        }
    }
}
