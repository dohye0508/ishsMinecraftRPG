package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;

import java.util.*;
import java.util.function.IntPredicate;

/**
 * A planning model of how fast a club can turn wild materials into school special resources, club
 * special items and legendary items, read from festival-quests.yml and festival.yml. It answers "how
 * early could this happen", so it is optimistic on purpose: an undefended base, no deaths, every
 * member gathering in parallel, and no time lost except the assumed setup and one trip to the
 * school. The pacing targets below must hold even against those best cases.
 */
public final class PacingModel {
    /** Design targets in seconds. Planners tune costs, limits and times in yml, not these. */
    public static final int FIRST_SPECIAL_MIN = 4 * 60, FIRST_SPECIAL_MAX = 7 * 60;
    public static final int CONQUEST_MIN = 12 * 60;
    /** No single club can take all five other bases, with club items and legends, before the late phase. */
    public static final int SWEEP_MIN = 20 * 60;
    public static final int LEGEND_MIN = 18 * 60, LEGEND_MAX = 24 * 60;
    /** A legendary must take at least this many school special resources: the team has to commit. */
    public static final int LEGEND_MIN_RESOURCES = 6;
    /** At least this many clubs must be able to conquer a base within a round, so rounds reach a late phase. */
    public static final int ROUND_MINUTES = 30, CLUBS_THAT_CAN_CONQUER = 4;

    private static final int STEP = 5, HORIZON = 60 * 60, MAX_COPIES = 12;

    /** One school quest: what it costs and how often it can be completed. */
    public record Recipe(String team, Map<String, Integer> cost, SchoolSupply.Limit limit) {}

    /** The planner's guesses about play, from {@code pacing} in festival-quests.yml. */
    public record Assumptions(
            int setupSeconds, int tripSeconds, int typicalTeam, int coordinatedTeam, Map<String, Integer> gatherSeconds) {
        static Assumptions read(ConfigurationSection s) {
            if (s == null) throw new IllegalArgumentException("festival-quests.yml 의 pacing 항목을 확인하세요");
            ConfigurationSection g = s.getConfigurationSection("gather-seconds");
            if (g == null) throw new IllegalArgumentException("pacing.gather-seconds 를 확인하세요");
            Map<String, Integer> gather = new HashMap<>();
            for (String key : g.getKeys(false)) {
                if (Material.getMaterial(key) == null)
                    throw new IllegalArgumentException("pacing.gather-seconds 의 재료 이름을 확인하세요: " + key);
                gather.put(key, SiegeAbility.whole(g, key, 0, 3600, "pacing.gather-seconds."));
            }
            int typical = SiegeAbility.whole(s, "typical-team", 3, 50, "pacing.");
            int coordinated = SiegeAbility.whole(s, "coordinated-team", 6, 50, "pacing.");
            if (typical < 1 || coordinated < typical)
                throw new IllegalArgumentException("pacing 의 typical-team 은 1 이상, coordinated-team 은 그 이상이어야 합니다");
            return new Assumptions(
                    SiegeAbility.whole(s, "setup-seconds", 0, 3600, "pacing."),
                    SiegeAbility.whole(s, "trip-seconds", 0, 3600, "pacing."),
                    typical,
                    coordinated,
                    Map.copyOf(gather));
        }
    }

    /** Times in seconds from the round start; -1 when it cannot happen within an hour. */
    public record Report(
            Map<String, Integer> firstSpecialTypical,
            Map<String, Integer> firstSpecialCoordinated,
            Map<String, Integer> conquestCoordinated,
            Map<String, Integer> conquestTypical,
            Map<String, Integer> sweepCoordinated,
            Map<String, Integer> legendCoordinated,
            Map<String, Integer> legendResources) {}

    private final Map<String, Recipe> recipes;
    private final Map<String, List<String>> weapons;
    private final Map<String, SiegeAbility> siege;
    private final List<String> legendary;
    private final Set<String> special;
    private final int health;
    private final Assumptions assume;
    private final Map<String, Integer> startCache = new HashMap<>();

    /**
     * @param weapons each club's special items, in report order
     * @param special the school special resources
     */
    public PacingModel(
            Map<String, Recipe> recipes,
            Map<String, List<String>> weapons,
            Map<String, SiegeAbility> siege,
            Collection<String> legendary,
            Collection<String> special,
            int health,
            Assumptions assume) {
        this.recipes = Map.copyOf(recipes);
        this.weapons = Collections.unmodifiableMap(new LinkedHashMap<>(weapons));
        this.siege = Map.copyOf(siege);
        this.legendary = List.copyOf(new TreeSet<>(legendary));
        this.special = Set.copyOf(special);
        this.health = health;
        this.assume = assume;
        for (String id : this.recipes.keySet()) rawSeconds(id, new HashSet<>()); // missing gather times and loops
    }

    /** Builds the model from school quests and festival settings. */
    static PacingModel of(
            Map<String, Recipe> recipes, Collection<String> special, FestivalSettings settings, ConfigurationSection pacing) {
        Map<String, List<String>> byTeam = new LinkedHashMap<>();
        for (String team : FestivalMatch.TEAMS) byTeam.put(team, new ArrayList<>());
        settings.weapons.forEach((item, team) -> byTeam.get(team).add(item));
        byTeam.values().forEach(Collections::sort);
        return new PacingModel(
                recipes, byTeam, settings.siege, settings.legendary, special, settings.health, Assumptions.read(pacing));
    }

    // ------------------------------------------------------------------ time and materials

    private int gather(String material) {
        Integer s = assume.gatherSeconds().get(material);
        if (s == null)
            throw new IllegalArgumentException(
                    "pacing.gather-seconds 에 " + material + " 1개를 모으는 데 걸리는 시간(초)을 적어 주세요");
        return s;
    }

    /** Seconds of one person's wild gathering behind one {@code id}, through every ingredient. */
    private long rawSeconds(String id, Set<String> path) {
        Recipe r = recipes.get(id);
        if (r == null) return gather(id);
        if (!path.add(id)) throw new IllegalArgumentException("의뢰 재료가 서로를 순환합니다: " + id);
        long total = 0;
        for (var c : r.cost.entrySet()) total += c.getValue() * rawSeconds(c.getKey(), path);
        path.remove(id);
        return total;
    }

    private static long ceilDiv(long a, int b) {
        return (a + b - 1) / b;
    }

    /** Earliest time a team of {@code workers} can complete {@code id} the first time. */
    private int start(String id, int workers) {
        String key = id + "@" + workers;
        Integer cached = startCache.get(key);
        if (cached != null) return cached;
        Recipe r = recipes.get(id);
        long t = assume.setupSeconds() + assume.tripSeconds() + ceilDiv(rawSeconds(id, new HashSet<>()), workers);
        t = Math.max(t, r.limit.opensAtMinute() * 60L);
        for (var c : r.cost.entrySet()) {
            Recipe child = recipes.get(c.getKey());
            if (child == null) continue;
            // The n-th unit of an ingredient comes (n - 1) team cooldowns after the first.
            t = Math.max(t, start(c.getKey(), workers) + (long) (c.getValue() - 1) * child.limit.teamCooldownSeconds());
        }
        int result = (int) Math.min(t, Integer.MAX_VALUE);
        startCache.put(key, result);
        return result;
    }

    /** How many times one team can complete {@code id} by {@code t}, materials aside. */
    private int supply(String id, int t, int workers) {
        Recipe r = recipes.get(id);
        int first = start(id, workers);
        if (t < first) return 0;
        int cap = r.limit.perTeam() > 0 ? r.limit.perTeam() : Integer.MAX_VALUE;
        int cd = r.limit.teamCooldownSeconds();
        long n = cd == 0 ? Integer.MAX_VALUE : 1 + (t - first) / cd;
        return (int) Math.min(cap, n);
    }

    /** Every quest completion and wild material behind {@code demand}. */
    private Map<String, Integer> expand(Map<String, Integer> demand) {
        Map<String, Integer> all = new HashMap<>();
        Deque<Map.Entry<String, Integer>> todo = new ArrayDeque<>(demand.entrySet());
        while (!todo.isEmpty()) {
            var e = todo.pop();
            if (e.getValue() <= 0) continue;
            all.merge(e.getKey(), e.getValue(), Integer::sum);
            Recipe r = recipes.get(e.getKey());
            if (r != null)
                for (var c : r.cost.entrySet()) todo.push(Map.entry(c.getKey(), c.getValue() * e.getValue()));
        }
        return all;
    }

    /** Whether one team of {@code workers} can hold everything in {@code demand} at {@code t}. */
    boolean feasible(int t, Map<String, Integer> demand, int workers) {
        long raw = 0;
        boolean any = false;
        for (var e : expand(demand).entrySet()) {
            if (recipes.containsKey(e.getKey())) {
                any = true;
                if (e.getValue() > supply(e.getKey(), t, workers)) return false;
            } else raw += (long) e.getValue() * gather(e.getKey());
        }
        return !any || assume.setupSeconds() + assume.tripSeconds() + ceilDiv(raw, workers) <= t;
    }

    // ------------------------------------------------------------------ damage

    /** Damage a set of club special items deals to a full, undefended base, used in the best order. */
    int damage(Map<String, Integer> items, int members) {
        int hp = health;
        List<Integer> flat = new ArrayList<>();
        for (var e : items.entrySet()) {
            SiegeAbility a = siege.get(e.getKey());
            if (a == null) continue;
            for (int i = 0; i < e.getValue(); i++) {
                // A percentage bites hardest while the base is full, so it goes first.
                if (a.type() == SiegeAbility.Type.PERCENT) hp -= a.roll(hp, 0, new Random(0));
                else flat.add(planned(a, members));
            }
        }
        for (int d : flat) hp -= d;
        return health - Math.max(0, hp);
    }

    /** One use's damage for planning: a gamble's expected value, a swarm with the whole team. */
    static int planned(SiegeAbility a, int members) {
        return switch (a.type()) {
            case CORRODE -> a.damage() * a.seconds();
            case SWARM -> Math.min(a.max(), a.damage() + a.perMember() * Math.max(1, members));
            case GAMBLE -> {
                long weight = 0, sum = 0;
                for (var o : a.outcomes()) {
                    weight += o.weight();
                    sum += (long) o.damage() * o.weight();
                }
                yield weight == 0 ? 0 : (int) Math.round((double) sum / weight);
            }
            default -> a.damage();
        };
    }

    /** The most damage {@code team} can hold in club special items at {@code t}. */
    int maxDamage(String team, int t, int workers) {
        return maxDamage(team, t, workers, Map.of());
    }

    /** The same, while the team also builds everything in {@code also}. */
    int maxDamage(String team, int t, int workers, Map<String, Integer> also) {
        List<String> own = weapons.getOrDefault(team, List.of()).stream().filter(recipes::containsKey).toList();
        int best = 0;
        int[] counts = new int[own.size()];
        while (true) {
            Map<String, Integer> items = new HashMap<>(), pick = new HashMap<>(also);
            for (int i = 0; i < own.size(); i++)
                if (counts[i] > 0) {
                    items.put(own.get(i), counts[i]);
                    pick.merge(own.get(i), counts[i], Integer::sum);
                }
            if (!items.isEmpty() && feasible(t, pick, workers)) best = Math.max(best, damage(items, workers));
            int i = 0;
            while (i < own.size() && counts[i] == MAX_COPIES) counts[i++] = 0;
            if (i == own.size()) return best;
            counts[i]++;
        }
    }

    /** Whether {@code team} could have taken every other base by {@code t}: legends and club items together. */
    private boolean sweeps(String team, int t, int workers) {
        int bases = weapons.size() - 1;
        List<String> legends = legendary.stream().filter(recipes::containsKey).toList();
        for (int mask = 0; mask < 1 << legends.size(); mask++) {
            Map<String, Integer> built = new HashMap<>();
            for (int i = 0; i < legends.size(); i++) if ((mask & 1 << i) != 0) built.put(legends.get(i), 1);
            if (!built.isEmpty() && !feasible(t, built, workers)) continue;
            // Each legend destroys one base; club items must deal the rest.
            int left = Math.max(0, bases - built.size());
            if (left == 0 || maxDamage(team, t, workers, built) >= left * health) return true;
        }
        return false;
    }

    /** The first time, to {@link #STEP} seconds, from which {@code done} holds; -1 if never within an hour. */
    private static int firstTime(IntPredicate done) {
        if (!done.test(HORIZON)) return -1;
        int lo = 0, hi = HORIZON / STEP;
        while (lo < hi) {
            int mid = (lo + hi) / 2;
            if (done.test(mid * STEP)) hi = mid;
            else lo = mid + 1;
        }
        return lo * STEP;
    }

    public Report report() {
        int typical = assume.typicalTeam(), coordinated = assume.coordinatedTeam();
        Map<String, Integer> firstTypical = new LinkedHashMap<>(), firstCoordinated = new LinkedHashMap<>();
        Map<String, Integer> conquest = new LinkedHashMap<>(), conquestTypical = new LinkedHashMap<>();
        Map<String, Integer> sweep = new LinkedHashMap<>();
        for (String team : weapons.keySet()) {
            List<String> own = weapons.get(team).stream().filter(recipes::containsKey).toList();
            firstTypical.put(team, firstTime(t -> own.stream().anyMatch(w -> feasible(t, Map.of(w, 1), typical))));
            firstCoordinated.put(team, firstTime(t -> own.stream().anyMatch(w -> feasible(t, Map.of(w, 1), coordinated))));
            conquest.put(team, firstTime(t -> maxDamage(team, t, coordinated) >= health));
            conquestTypical.put(team, firstTime(t -> maxDamage(team, t, typical) >= health));
            sweep.put(team, firstTime(t -> sweeps(team, t, coordinated)));
        }
        Map<String, Integer> legend = new LinkedHashMap<>(), resources = new LinkedHashMap<>();
        for (String id : legendary) {
            if (!recipes.containsKey(id)) continue;
            legend.put(id, firstTime(t -> feasible(t, Map.of(id, 1), coordinated)));
            int n = 0;
            for (var e : expand(Map.of(id, 1)).entrySet()) if (special.contains(e.getKey())) n += e.getValue();
            resources.put(id, n);
        }
        return new Report(firstTypical, firstCoordinated, conquest, conquestTypical, sweep, legend, resources);
    }

    /** Planner-readable lines for every broken target; empty when all hold. */
    public static List<String> problems(Report r) {
        List<String> out = new ArrayList<>();
        r.firstSpecialTypical.forEach((team, t) -> {
            if (t < FIRST_SPECIAL_MIN || t > FIRST_SPECIAL_MAX)
                out.add(team + " 첫 특수 아이템 " + clock(t) + " — 목표 " + clock(FIRST_SPECIAL_MIN) + "~" + clock(FIRST_SPECIAL_MAX) + " (보통 팀)");
        });
        r.conquestCoordinated.forEach((team, t) -> {
            if (t >= 0 && t < CONQUEST_MIN)
                out.add(team + " 거점 정복 가능 " + clock(t) + " — 목표 " + clock(CONQUEST_MIN) + " 이후 (손발이 맞는 팀)");
        });
        r.sweepCoordinated.forEach((team, t) -> {
            if (t >= 0 && t < SWEEP_MIN)
                out.add(team + " 혼자 다른 거점을 모두 정복 가능 " + clock(t) + " — 목표 " + clock(SWEEP_MIN) + " 이후 (경기가 후반 전에 끝남)");
        });
        long able = r.conquestCoordinated.values().stream().filter(t -> t >= 0 && t <= ROUND_MINUTES * 60).count();
        if (able < Math.min(CLUBS_THAT_CAN_CONQUER, r.conquestCoordinated.size()))
            out.add(ROUND_MINUTES + "분 안에 거점을 정복할 수 있는 동아리가 " + able + "곳 — 목표 " + CLUBS_THAT_CAN_CONQUER + "곳 이상 (경기 후반이 너무 조용함)");
        r.legendCoordinated.forEach((id, t) -> {
            if (t < LEGEND_MIN || t > LEGEND_MAX)
                out.add(id + " 최초 완성 " + clock(t) + " — 목표 " + clock(LEGEND_MIN) + "~" + clock(LEGEND_MAX));
        });
        r.legendResources.forEach((id, n) -> {
            if (n < LEGEND_MIN_RESOURCES)
                out.add(id + " 에 드는 학교 특수 자원 " + n + "개 — 목표 " + LEGEND_MIN_RESOURCES + "개 이상");
        });
        return out;
    }

    /** "12:05", or "없음" for -1. */
    public static String clock(int seconds) {
        return seconds < 0 ? "없음" : FestivalGame.clock(seconds);
    }
}
