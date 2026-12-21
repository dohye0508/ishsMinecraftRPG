package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 스킬이 거점에 주는 피해의 한도. 한 번에 {@code maxPerHit} 까지, 한 사람이 최근 {@code windowMillis} 동안
 * {@code perWindow} 까지만 줄 수 있다. 특수 아이템 피해는 세지 않는다. 서버 없이 테스트할 수 있는 계산만 한다.
 */
public final class SkillSiegeLimit {
    private record Hit(long at, int amount) {}

    private final Map<UUID, Deque<Hit>> hits = new HashMap<>();

    /** {@code wanted} 중 지금 줄 수 있는 피해 (기록은 하지 않는다). 0 이면 한도를 다 썼다. */
    public int allowed(UUID player, int wanted, int maxPerHit, int perWindow, long windowMillis, long now) {
        if (wanted <= 0 || maxPerHit <= 0 || perWindow <= 0) return 0;
        int used = used(player, windowMillis, now);
        return Math.max(0, Math.min(Math.min(wanted, maxPerHit), perWindow - used));
    }

    /** 최근 windowMillis 동안 player 가 스킬로 준 거점 피해 합계 */
    public int used(UUID player, long windowMillis, long now) {
        Deque<Hit> list = hits.get(player);
        if (list == null) return 0;
        while (!list.isEmpty() && list.peekFirst().at() <= now - windowMillis) list.pollFirst();
        if (list.isEmpty()) {
            hits.remove(player);
            return 0;
        }
        int sum = 0;
        for (Hit h : list) sum += h.amount();
        return sum;
    }

    /** 실제로 들어간 피해를 기록한다 */
    public void record(UUID player, int dealt, long now) {
        if (dealt > 0) hits.computeIfAbsent(player, k -> new ArrayDeque<>()).addLast(new Hit(now, dealt));
    }

    /** 새 경기: 모든 기록을 지운다 */
    public void clear() {
        hits.clear();
    }
}
