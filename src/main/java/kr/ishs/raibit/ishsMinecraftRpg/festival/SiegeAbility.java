package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.configuration.ConfigurationSection;

import java.util.*;

/** One club special item's siege effect, read from festival.yml {@code siege.<item id>}. */
public record SiegeAbility(
        Type type,
        int damage,
        double radius,
        int seconds,
        double speed,
        int perMember,
        int max,
        double percent,
        int heal,
        List<Outcome> outcomes) {

    public enum Type {
        /** Flat damage on a right-clicked enemy core. */
        DAMAGE,
        /** Flat damage, and the core can be hit from {@code range} blocks away. */
        THROW,
        /** Damage, then pulls enemies within {@code radius} of the core toward it. */
        PULL,
        /** Enemy core loses its hit cooldown and cannot be repaired for {@code seconds}. */
        LOCK,
        /** Damage, and defenders within {@code radius} of the core glow for {@code seconds}. */
        REVEAL,
        /** A charge on the core explodes after {@code seconds} unless a defender breaks it. */
        CHARGE,
        /** {@code damage} every second for {@code seconds}. */
        CORRODE,
        /** A cart drives to an aimed core within {@code range} and explodes; defenders can break it. */
        CART,
        /** {@code damage} + {@code per-member} for each teammate within {@code radius}, up to {@code max}. */
        SWARM,
        /** Damage drawn from weighted {@code outcomes}; 0 is a miss. */
        GAMBLE,
        /** {@code percent}% of the core's current health. */
        PERCENT,
        /** Damage, and teammates within {@code radius} get Strength and Speed for {@code seconds}. */
        RALLY,
        /** Damage, and the user's own core heals by {@code heal}. */
        DRAIN
    }

    public record Outcome(int damage, int weight) {}

    /** Upper bound for planner-entered amounts, well below where int arithmetic could overflow. */
    static final int LIMIT = 1_000_000;

    /**
     * Reads a whole number without Bukkit's silent narrowing: {@code .nan}, {@code .inf}, {@code 2.5}
     * and values outside {@code 0..max} are rejected instead of turning into 0 or a clamped value.
     */
    static int whole(ConfigurationSection s, String key, int fallback, int max, String where) {
        Object raw = s.get(key);
        if (raw == null) return fallback;
        if (!(raw instanceof Number n)
                || !Double.isFinite(n.doubleValue())
                || n.doubleValue() != Math.rint(n.doubleValue())
                || n.doubleValue() < 0
                || n.doubleValue() > max)
            throw new IllegalArgumentException(where + key + " 는 0 이상 " + max + " 이하의 정수여야 합니다: " + raw);
        return n.intValue();
    }

    static SiegeAbility basic(int damage) {
        return new SiegeAbility(Type.DAMAGE, damage, 0, 0, 0, 0, 0, 0, 0, List.of());
    }

    static SiegeAbility read(String id, ConfigurationSection s) {
        String name = s.getString("type", "DAMAGE").toUpperCase(Locale.ROOT);
        Type type;
        try {
            type = Type.valueOf(name);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                    "siege." + id + ".type 값을 확인하세요: " + name + " (가능: " + Arrays.toString(Type.values()) + ")");
        }
        String at = "siege." + id + ".";
        int damage = whole(s, "damage", 0, LIMIT, at);
        double radius = s.getDouble("radius", s.getDouble("range", 0));
        int seconds = whole(s, "seconds", 0, 3600, at);
        double speed = s.getDouble("speed", 8);
        int perMember = whole(s, "per-member", 0, LIMIT, at);
        int max = whole(s, "max", 0, LIMIT, at);
        double percent = s.getDouble("percent", 0);
        int heal = whole(s, "heal", 0, LIMIT, at);
        List<Outcome> outcomes = new ArrayList<>();
        if (s.contains("outcomes") && !s.isConfigurationSection("outcomes"))
            throw new IllegalArgumentException("siege." + id + ".outcomes 는 '\"피해량\": 가중치' 목록이어야 합니다");
        ConfigurationSection odds = s.getConfigurationSection("outcomes");
        if (odds != null)
            for (String key : odds.getKeys(false)) {
                int value;
                try {
                    value = Integer.parseInt(key.trim());
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("siege." + id + ".outcomes 의 피해량은 숫자여야 합니다: " + key);
                }
                outcomes.add(new Outcome(value, whole(odds, key, 0, LIMIT, at + "outcomes.")));
            }
        var ability =
                new SiegeAbility(
                        type, damage, radius, seconds, speed, perMember, max, percent, heal,
                        List.copyOf(outcomes));
        String problem = ability.problem();
        if (problem != null) throw new IllegalArgumentException("siege." + id + ": " + problem);
        return ability;
    }

    private String problem() {
        if (!Double.isFinite(radius) || !Double.isFinite(speed) || !Double.isFinite(percent))
            return "range/radius, speed, percent 는 숫자여야 합니다";
        boolean mayBeZero = type == Type.LOCK || type == Type.RALLY || type == Type.GAMBLE || type == Type.PERCENT;
        if (damage < 0 || (damage == 0 && !mayBeZero)) return "damage 는 1 이상이어야 합니다";
        switch (type) {
            case THROW, CART, PULL, REVEAL, SWARM, RALLY -> {
                if (radius <= 0) return "range/radius 는 0보다 커야 합니다";
            }
            default -> {}
        }
        switch (type) {
            case LOCK, REVEAL, CHARGE, CORRODE, RALLY -> {
                if (seconds < 1) return "seconds 는 1 이상이어야 합니다";
            }
            default -> {}
        }
        if (type == Type.CART && speed <= 0) return "speed 는 0보다 커야 합니다";
        if (type == Type.SWARM && (perMember < 0 || max < damage)) return "per-member 는 0 이상, max 는 damage 이상이어야 합니다";
        if (type == Type.PERCENT && (percent <= 0 || percent > 100)) return "percent 는 0 초과 100 이하여야 합니다";
        if (type == Type.DRAIN && heal < 0) return "heal 은 0 이상이어야 합니다";
        if (type == Type.GAMBLE) {
            if (outcomes.isEmpty()) return "outcomes 에 '피해량: 가중치'를 하나 이상 넣으세요";
            long total = 0;
            for (Outcome o : outcomes) {
                if (o.damage < 0 || o.weight < 1) return "outcomes 의 피해량은 0 이상, 가중치는 1 이상이어야 합니다";
                total += o.weight;
            }
            if (total > Integer.MAX_VALUE) return "outcomes 가중치의 합이 너무 큽니다";
        }
        return null;
    }

    /** Damage this use deals to a core with {@code targetHp}, with {@code allies} teammates nearby. */
    int roll(int targetHp, int allies, Random random) {
        return switch (type) {
            case PERCENT ->
                    targetHp <= 0 ? 0 : Math.max(1, (int) Math.round(targetHp * percent / 100.0));
            case SWARM -> Math.min(max, damage + perMember * Math.max(0, allies));
            case GAMBLE -> {
                int total = outcomes.stream().mapToInt(Outcome::weight).sum();
                int pick = random.nextInt(total);
                for (Outcome o : outcomes) {
                    pick -= o.weight;
                    if (pick < 0) yield o.damage;
                }
                yield 0;
            }
            default -> damage;
        };
    }
}
