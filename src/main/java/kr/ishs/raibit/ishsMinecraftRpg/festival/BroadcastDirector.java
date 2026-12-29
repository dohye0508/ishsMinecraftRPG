package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.*;

/** 중계 화면 한 대의 시점 선택. 시간은 밀리초 단위다. */
final class BroadcastDirector {
    private static final long ROTATE = 15_000;
    private static final long DWELL = 5_000;
    private static final long RECENT = 8_000;

    /** 참가자 시점 또는 거점 전경. */
    record Shot(UUID player, String base) {}

    private enum Priority { CAPTURE, SIEGE, PVP }

    private record Moment(UUID attacker, UUID victim, String base, long at) {}

    private final Map<Priority, Moment> pending = new EnumMap<>(Priority.class);
    private final Map<UUID, Long> retryAfter = new HashMap<>();
    private UUID pinned;
    private UUID lastPlayer;
    private Shot current;
    private long since;

    void pin(UUID player) {
        pinned = player;
        if (player != null) retryAfter.remove(player);
        pending.clear();
    }

    boolean fixed() {
        return pinned != null;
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
        if (pinned != null && live.contains(pinned)) return show(new Shot(pinned, null), now);
        pinned = null;

        boolean following = current != null && current.player != null && live.contains(current.player);
        boolean panorama = current != null && current.base != null;
        if ((following || panorama) && now - since < DWELL) return current;

        boolean rotate = !following || now - since >= ROTATE;
        Shot highlight = highlight(live, rotate, now);
        pending.clear();
        if (highlight != null) return show(highlight, now);
        if (!rotate) return current;
        if (live.isEmpty()) return current = null;
        int next = lastPlayer == null ? 0 : (live.indexOf(lastPlayer) + 1) % live.size();
        return show(new Shot(live.get(next), null), now);
    }

    private Shot highlight(List<UUID> live, boolean rotate, long now) {
        // 같은 교전의 양쪽을 번갈아 비추지 않는다. 15초가 지나면 다른 참가자에게 넘긴다.
        for (var entry : pending.entrySet()) {
            Moment event = entry.getValue();
            if (now - event.at > RECENT) continue;
            if (entry.getKey() == Priority.CAPTURE) return new Shot(null, event.base);
            if (!rotate && (current.player.equals(event.attacker) || current.player.equals(event.victim)))
                return current;
            if (live.contains(event.attacker) && (!rotate || !event.attacker.equals(lastPlayer)))
                return new Shot(event.attacker, null);
            if (event.victim != null && live.contains(event.victim) && (!rotate || !event.victim.equals(lastPlayer)))
                return new Shot(event.victim, null);
            // 시한 화약이나 자동차는 설치자가 접속을 끊은 뒤에도 거점에 피해를 준다.
            if (event.base != null && !live.contains(event.attacker)) return new Shot(null, event.base);
        }
        return null;
    }

    private Shot show(Shot next, long now) {
        if (!next.equals(current)) since = now;
        if (next.player != null) lastPlayer = next.player;
        return current = next;
    }
}
