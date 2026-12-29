package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.*;

/** 중계 화면 한 대의 시점 선택. 시간은 밀리초 단위다. */
final class BroadcastDirector {
    private static final long ROTATE = 15_000;
    private static final long CHASE = 8_000;
    private static final long DWELL = 5_000;
    private static final long RECENT = 8_000;

    /** 교전은 두 선수, 거점 공격은 공격자와 신호기를 한 화면에 담는다. */
    record Shot(UUID player, UUID opponent, String base) {
        static Shot solo(UUID player) {
            return new Shot(player, null, null);
        }
    }

    private enum Priority { CAPTURE, SIEGE, PVP }

    private record Moment(UUID attacker, UUID victim, String base, long at) {}

    private final Map<Priority, Moment> pending = new EnumMap<>(Priority.class);
    private final Map<UUID, Long> retryAfter = new HashMap<>();
    private UUID pinned;
    private UUID lastPlayer;
    private Shot current;
    private long since;
    private long holdUntil;

    void pin(UUID player) {
        pinned = player;
        if (player != null) retryAfter.remove(player);
        holdUntil = 0;
        pending.clear();
    }

    boolean fixed() {
        return pinned != null;
    }

    boolean firstPerson(long now) {
        return fixed() || (current != null && current.base == null && current.opponent == null && now - since >= CHASE);
    }

    void fight(UUID attacker, UUID victim, long now) {
        pending.put(Priority.PVP, new Moment(attacker, victim, null, now));
    }

    void strike(UUID attacker, String base, boolean captured, long now) {
        pending.put(captured ? Priority.CAPTURE : Priority.SIEGE, new Moment(attacker, null, base, now));
    }

    /** 즉시 부활하거나 카메라 연결이 거부된 참가자를 곧바로 다시 고르지 않는다. */
    void unavailable(UUID player, long now) {
        retryAfter.put(player, now + DWELL);
        if (player.equals(pinned)) pinned = null;
        if (current != null && player.equals(current.player)) current = null;
    }

    Shot choose(List<UUID> live, long now) {
        retryAfter.values().removeIf(until -> until <= now);
        if (!retryAfter.isEmpty()) live = live.stream().filter(id -> !retryAfter.containsKey(id)).toList();
        if (pinned != null && live.contains(pinned)) return show(Shot.solo(pinned), now);
        pinned = null;

        boolean following = current != null && current.player != null && live.contains(current.player);
        if (following && current.opponent != null && !live.contains(current.opponent))
            current = Shot.solo(current.player);
        boolean panorama = current != null && current.player == null;
        if ((following || panorama) && now - since < DWELL) return current;

        boolean rotate = !following || now - since >= ROTATE;
        Shot highlight = highlight(live, rotate, now);
        pending.clear();
        if (highlight != null) {
            // 같은 교전이나 거점 공격이 이어지면 타격 사이에 선수 시점으로 튀지 않는다.
            // 다른 사건은 우선순위대로 전환하고 15초 순환은 처음 잡은 시각을 따른다.
            holdUntil = now + DWELL;
            return show(highlight, now);
        }
        if (!rotate) {
            if (now >= holdUntil && (current.base != null || current.opponent != null))
                current = Shot.solo(current.player);
            return current;
        }
        if (live.isEmpty()) return current = null;
        int next = lastPlayer == null ? 0 : (live.indexOf(lastPlayer) + 1) % live.size();
        since = now;
        return show(Shot.solo(live.get(next)), now);
    }

    private Shot highlight(List<UUID> live, boolean rotate, long now) {
        // 같은 교전의 양쪽을 번갈아 비추지 않는다. 15초가 지나면 다른 참가자에게 넘긴다.
        for (var entry : pending.entrySet()) {
            Moment event = entry.getValue();
            if (now - event.at > RECENT) continue;
            if (entry.getKey() == Priority.CAPTURE) return new Shot(null, null, event.base);
            if (live.contains(event.attacker) && (!rotate || !event.attacker.equals(lastPlayer))) {
                if (event.base != null) return new Shot(event.attacker, null, event.base);
                if (event.victim != null && live.contains(event.victim)) {
                    if (!rotate && current.player.equals(event.victim))
                        return new Shot(event.victim, event.attacker, null);
                    return new Shot(event.attacker, event.victim, null);
                }
                return Shot.solo(event.attacker);
            }
            if (event.victim != null && live.contains(event.victim) && (!rotate || !event.victim.equals(lastPlayer)))
                return Shot.solo(event.victim);
            // 시한 화약이나 자동차는 설치자가 접속을 끊은 뒤에도 거점에 피해를 준다.
            if (event.base != null && !live.contains(event.attacker)) return new Shot(null, null, event.base);
        }
        return null;
    }

    private Shot show(Shot next, long now) {
        if (!next.equals(current)) since = now;
        if (next.player != null) lastPlayer = next.player;
        return current = next;
    }
}
