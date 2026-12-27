package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * A quest's {@code lure} in festival-quests.yml: instead of trading at the NPC, the team pays at
 * {@code pot}, the NPC walks along {@code path} to look, and anyone on the team takes the reward from
 * {@code desk} while the NPC is away.
 *
 * @param path where the NPC walks after leaving its own spot; it stops at the last point
 * @param awaySeconds seconds from leaving the desk until the NPC is back
 * @param guarded said at the desk while the NPC is still there
 */
record Lure(
        FestivalSettings.Point pot,
        FestivalSettings.Point desk,
        List<FestivalSettings.Point> path,
        int awaySeconds,
        String guarded,
        String leaves,
        String arrives,
        String returns) {
    /** Blocks per second, a little faster than a walking player. */
    static final double SPEED = 4.5;
    /** Nobody can take the reward while the NPC is within this many blocks of the desk. */
    static final double SAFE_DISTANCE = 6;

    private static final Set<String> KEYS =
            Set.of("pot", "desk", "path", "away-seconds", "guarded", "leaves", "arrives", "returns");

    /**
     * Reads {@code quests.<id>.lure}, or null without one. Only the server's own file counts, so
     * deleting it there brings back the plain trade instead of the bundled scene.
     */
    static Lure read(ConfigurationSection quest, String id) {
        if (!quest.contains("lure", true)) return null;
        String at = "quests." + id + ".lure";
        if (!quest.isConfigurationSection("lure"))
            throw new IllegalArgumentException(at + " 는 '키: 값' 목록이어야 합니다");
        ConfigurationSection s = quest.getConfigurationSection("lure");
        for (String key : s.getKeys(false))
            if (!KEYS.contains(key))
                throw new IllegalArgumentException(at + "." + key + " 는 알 수 없는 항목입니다 (가능: " + new TreeSet<>(KEYS) + ")");
        FestivalSettings.Point pot = point(s.getList("pot"), at + ".pot"), desk = point(s.getList("desk"), at + ".desk");
        List<FestivalSettings.Point> path = new ArrayList<>();
        for (Object p : Objects.requireNonNullElse(s.getList("path"), List.of())) path.add(point(p, at + ".path"));
        if (path.isEmpty()) throw new IllegalArgumentException(at + ".path 에 NPC가 걸어갈 좌표를 한 곳 이상 적으세요");
        if (pot.equals(desk)) throw new IllegalArgumentException(at + " 의 pot 과 desk 좌표가 같습니다");
        if (center(path.get(path.size() - 1)).distance(center(desk)) <= SAFE_DISTANCE)
            throw new IllegalArgumentException(
                    at + ".path 의 마지막 좌표는 desk 에서 " + (int) SAFE_DISTANCE + "칸보다 멀어야 합니다. 가까우면 아무도 보상을 가져갈 수 없습니다");
        int away = SiegeAbility.whole(s, "away-seconds", 0, 600, at + ".");
        if (away < 10) throw new IllegalArgumentException(at + ".away-seconds 는 10초 이상이어야 합니다");
        return new Lure(
                pot, desk, List.copyOf(path), away,
                line(s, "guarded", at), line(s, "leaves", at), line(s, "arrives", at), line(s, "returns", at));
    }

    private static FestivalSettings.Point point(Object value, String at) {
        if (!(value instanceof List<?> v) || v.size() != 3 || !v.stream().allMatch(Integer.class::isInstance))
            throw new IllegalArgumentException(at + " 좌표는 [X, Y, Z] 처럼 정수 세 개로 적습니다");
        return new FestivalSettings.Point((Integer) v.get(0), (Integer) v.get(1), (Integer) v.get(2));
    }

    private static String line(ConfigurationSection s, String key, String at) {
        String text = s.getString(key, "");
        if (text.isBlank()) throw new IllegalArgumentException(at + "." + key + " 에 문구를 적으세요");
        return text;
    }

    static Vector center(FestivalSettings.Point p) {
        return new Vector(p.x() + .5, p.y(), p.z() + .5);
    }

    /** The NPC's own spot followed by {@code path}. */
    List<Vector> route(Vector home) {
        List<Vector> out = new ArrayList<>();
        out.add(home.clone());
        for (FestivalSettings.Point p : path) out.add(center(p));
        return out;
    }

    static double length(List<Vector> route) {
        double sum = 0;
        for (int i = 1; i < route.size(); i++) sum += route.get(i).distance(route.get(i - 1));
        return sum;
    }

    /** The spot {@code walked} blocks along {@code route}, clamped to its ends. */
    static Vector along(List<Vector> route, double walked) {
        for (int i = 1; i < route.size(); i++) {
            Vector from = route.get(i - 1), step = route.get(i).clone().subtract(from);
            double n = step.length();
            if (walked < n) return from.clone().add(step.multiply(Math.max(0, walked) / n));
            walked -= n;
        }
        return route.get(route.size() - 1).clone();
    }

    /**
     * How far along the route the NPC is, {@code elapsed} seconds after leaving and {@code left}
     * seconds before it must be home: out, a stop at the end, and back just in time.
     */
    static double walked(double elapsed, double left, double length) {
        return Math.max(0, Math.min(length, SPEED * Math.min(elapsed, left)));
    }
}
