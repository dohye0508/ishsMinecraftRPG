package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.*;
import java.util.function.BiPredicate;

/** 같은 교전의 반격과 같은 거점의 연속 타격은 각각 한 장면으로 묶는다. */
final class BroadcastDirector {
    private static final long ROTATE = 15_000;
    private static final long CHASE = 8_000;
    private static final long RECENT = 5_000;

    record Shot(UUID player, UUID opponent, String base) {
        static Shot solo(UUID player) {
            return new Shot(player, null, null);
        }

        boolean involves(UUID id) {
            return id != null && (id.equals(player) || id.equals(opponent));
        }

        boolean overlaps(Shot other) {
            return involves(other.player) || involves(other.opponent) || (base != null && base.equals(other.base));
        }

        int priority() {
            return base == null ? 0 : player == null ? 2 : 1;
        }
    }

    private final Map<Shot, Long> moments = new LinkedHashMap<>();
    private final Map<UUID, Long> retryAfter = new HashMap<>();
    private UUID pinned;
    private UUID lastPlayer;
    private Shot current;
    private Shot second;
    private long since;

    void pin(UUID player) {
        pinned = player;
        if (player != null) retryAfter.remove(player);
        moments.clear();
        second = null;
    }

    boolean fixed() {
        return pinned != null;
    }

    boolean firstPerson(long now) {
        return fixed() || (current != null && current.base == null && current.opponent == null && now - since >= CHASE);
    }

    Shot second() {
        return second;
    }

    void fight(UUID attacker, UUID victim, long now) {
        if (fixed()) return;
        Shot reverse = new Shot(victim, attacker, null);
        Shot duel = moments.containsKey(reverse) ? reverse : new Shot(attacker, victim, null);
        moments.put(duel, now);
    }

    void strike(UUID attacker, String base, boolean captured, long now) {
        if (fixed()) return;
        moments.keySet().removeIf(shot -> base.equals(shot.base));
        moments.put(new Shot(captured ? null : attacker, null, base), now);
    }

    void unavailable(UUID player, long now) {
        retryAfter.put(player, now + RECENT);
        if (player.equals(pinned)) pinned = null;
        if (current != null && player.equals(current.player)) current = null;
    }

    /** 지금 다루고 있는 사건에 나오는 참가자인지 확인한다. */
    boolean busy(UUID player) {
        return player.equals(pinned) || moments.keySet().stream().anyMatch(shot -> shot.involves(player));
    }

    Shot choose(List<UUID> live, long now) {
        return choose(live, now, (first, other) -> false);
    }

    /** {@code together}가 허락한 두 장면은 {@link #second()}로 함께 내보낸다. */
    Shot choose(List<UUID> live, long now, BiPredicate<Shot, Shot> together) {
        retryAfter.values().removeIf(until -> until <= now);
        if (!retryAfter.isEmpty()) live = live.stream().filter(id -> !retryAfter.containsKey(id)).toList();
        if (pinned != null && live.contains(pinned)) return show(Shot.solo(pinned), now);
        pinned = null;

        // 새 피해가 들어오면 일반 추적을 바로 중단한다. 같은 우선순위에서는 기존 화면을 유지한다.
        moments.values().removeIf(at -> now - at >= RECENT);
        Set<UUID> online = new HashSet<>(live);
        List<Shot> active = moments.keySet().stream()
                .filter(s -> s.base != null || online.contains(s.player) && online.contains(s.opponent))
                .sorted(Comparator.comparingInt(Shot::priority).reversed()
                        .thenComparingInt(s -> s.equals(current) ? 0 : s.equals(second) ? 1 : 2)
                        .thenComparing(Comparator.comparingLong(moments::get).reversed()))
                .toList();
        Shot first = active.isEmpty() ? null : active.getFirst();
        Shot other = null;
        if (first != null) {
            for (Shot candidate : active) {
                if (!candidate.overlaps(first) && together.test(first, candidate)) {
                    other = candidate;
                    break;
                }
            }
            // 새 공격이 더 중요해도 양쪽 장면을 모두 보여 줄 수 있으면 좌우를 바꾸지 않는다.
            if (other != null && other.equals(current)) {
                other = first;
                first = current;
            }
        }
        second = visible(other, online);
        if (first != null) return show(visible(first, online), now);

        if (current != null && online.contains(current.player) && now - since < ROTATE) {
            if (current.opponent != null || current.base != null) return show(Shot.solo(current.player), now);
            return current;
        }
        if (live.isEmpty()) return current = null;
        int next = lastPlayer == null ? 0 : (live.indexOf(lastPlayer) + 1) % live.size();
        since = now;
        return show(Shot.solo(live.get(next)), now);
    }

    // 시한 화약과 자동차는 설치자가 나간 뒤에도 거점을 공격할 수 있다.
    private Shot visible(Shot shot, Set<UUID> live) {
        return shot != null && shot.player != null && !live.contains(shot.player)
                ? new Shot(null, null, shot.base) : shot;
    }

    private Shot show(Shot next, long now) {
        if (!next.equals(current)) since = now;
        if (next.player != null) lastPlayer = next.player;
        return current = next;
    }
}
