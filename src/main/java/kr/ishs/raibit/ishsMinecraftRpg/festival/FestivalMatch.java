package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** All match transitions run on the server thread. Publish a new snapshot only after saving it. */
public final class FestivalMatch {
    public static final List<String> TEAMS =
            List.of("WIN", "QUASAR", "TNT", "PLUTONIUM", "LOGIC", "LOTTOL");

    public enum Phase {
        WAITING,
        RUNNING,
        FINISHED
    }

    private final Path file;
    private Phase phase = Phase.WAITING;
    private String winner = "";
    private Map<String, Object> layout = Map.of();
    private Map<String, Integer> health = new LinkedHashMap<>();
    private Map<String, String> conquests = new LinkedHashMap<>();
    private Map<UUID, String> teams = new HashMap<>();
    private Set<UUID> out = new HashSet<>();
    private Map<UUID, Long> offlineCombatUntil = new HashMap<>();
    /** Base health the round started with; 0 for rounds saved before it was recorded. */
    private int maxHealth;

    public FestivalMatch(Path file) {
        this.file = file;
    }

    public void load() throws Exception {
        if (!Files.exists(file)) return;
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.load(file.toFile());
        if (yaml.getInt("format") != 1) throw new IOException("알 수 없는 경기 기록 형식");
        phase = Phase.valueOf(Objects.requireNonNull(yaml.getString("phase")));
        winner = yaml.getString("winner", "");
        maxHealth = Math.max(0, yaml.getInt("max-health", 0));
        ConfigurationSection savedLayout = yaml.getConfigurationSection("arena-layout");
        if (savedLayout != null) layout = FestivalSettings.readLayout(savedLayout);
        for (String team : TEAMS) {
            int hp = yaml.getInt("health." + team, -1);
            if (hp < 0) throw new IOException("거점 체력 데이터 누락: " + team);
            health.put(team, hp);
            String captor = yaml.getString("conquests." + team);
            if (captor != null) conquests.put(team, captor);
        }
        ConfigurationSection members = yaml.getConfigurationSection("members");
        if (members != null)
            for (String id : members.getKeys(false)) {
                String team = members.getString(id);
                if (!TEAMS.contains(team)) throw new IOException("참가 동아리 오류");
                teams.put(UUID.fromString(id), team);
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
                || (phase == Phase.FINISHED && !TEAMS.contains(winner)))
            throw new IOException("경기 생존 기록 불일치");
    }

    public Phase phase() {
        return phase;
    }

    public boolean running() {
        return phase == Phase.RUNNING;
    }

    public String winner() {
        return winner;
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

    void rememberLayout(Map<String, Object> original) {
        if (running() && layout.isEmpty()) update(next -> next.layout = original);
    }

    public boolean start(int maxHealth, Map<UUID, String> present) {
        return start(maxHealth, present, Map.of());
    }

    boolean start(int maxHealth, Map<UUID, String> present, Map<String, Object> original) {
        if (phase != Phase.WAITING || maxHealth < 1) return false;
        update(
                next -> {
                    next.phase = Phase.RUNNING;
                    next.maxHealth = maxHealth;
                    next.layout = original;
                    TEAMS.forEach(team -> next.health.put(team, maxHealth));
                    present.forEach(
                            (id, team) -> {
                                if (TEAMS.contains(team)) next.teams.put(id, team);
                            });
                });
        return true;
    }

    public boolean enroll(UUID id, String team) {
        if (teams.containsKey(id)) return team.equals(teams.get(id)) && !out.contains(id);
        if (!running() || !joinable(team)) return false;
        update(next -> next.teams.put(id, team));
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
                    int remaining = Math.max(0, next.hp(target) - damage);
                    next.health.put(target, remaining);
                    String own = next.team(id);
                    int ownHp = next.hp(own);
                    if (heal > 0 && ownHp > 0 && ownHp < maxHealth)
                        next.health.put(own, ownHp + Math.min(heal, maxHealth - ownHp));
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
        update(next -> next.health.put(own, next.hp(own) + Math.min(amount, maxHealth - next.hp(own))));
        return true;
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
        if (alive.size() == 1) {
            phase = Phase.FINISHED;
            winner = alive.iterator().next();
        }
    }

    private void update(Consumer<FestivalMatch> change) {
        FestivalMatch next = new FestivalMatch(file);
        next.phase = phase;
        next.winner = winner;
        next.maxHealth = maxHealth;
        next.layout = layout;
        next.health.putAll(health);
        next.conquests.putAll(conquests);
        next.teams.putAll(teams);
        next.out.addAll(out);
        long now = System.currentTimeMillis();
        offlineCombatUntil.forEach(
                (id, until) -> {
                    if (until > now) next.offlineCombatUntil.put(id, until);
                });
        change.accept(next);
        next.save();
        phase = next.phase;
        winner = next.winner;
        maxHealth = next.maxHealth;
        layout = next.layout;
        health = next.health;
        conquests = next.conquests;
        teams = next.teams;
        out = next.out;
        offlineCombatUntil = next.offlineCombatUntil;
    }

    private void save() {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.set("format", 1);
        yaml.set("phase", phase.name());
        yaml.set("winner", winner);
        if (maxHealth > 0) yaml.set("max-health", maxHealth);
        layout.forEach((path, value) -> yaml.set("arena-layout." + path, value));
        health.forEach((team, hp) -> yaml.set("health." + team, hp));
        conquests.forEach((team, captor) -> yaml.set("conquests." + team, captor));
        teams.forEach((id, team) -> yaml.set("members." + id, team));
        yaml.set("eliminated", out.stream().map(UUID::toString).sorted().toList());
        offlineCombatUntil.forEach((id, until) -> yaml.set("offline-combat-until." + id, until));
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
