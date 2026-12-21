package kr.ishs.raibit.ishsMinecraftRpg.skill;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * 스킬별 쿨타임. 플레이어마다, 스킬(SkillDef#key)마다 따로 센다.
 * "쿨타임 끄기" 플래그가 켜진 플레이어(RAIBIT 관리자 모드 등)는 쿨타임이 없다.
 * 시계를 바꿔 끼울 수 있어 서버 없이 테스트할 수 있다.
 */
public final class SkillCooldowns {

    private final LongSupplier clock; // 밀리초
    private final Map<UUID, Map<String, Long>> readyAt = new ConcurrentHashMap<>();
    private final Set<UUID> disabled = ConcurrentHashMap.newKeySet();

    public SkillCooldowns() {
        this(System::currentTimeMillis);
    }

    public SkillCooldowns(LongSupplier clockMillis) {
        this.clock = clockMillis;
    }

    /** 스킬을 쓴 직후 호출: seconds 초 동안 다시 쓸 수 없다 */
    public void start(UUID player, String skillKey, double seconds) {
        if (seconds <= 0) {
            clear(player, skillKey);
            return;
        }
        readyAt.computeIfAbsent(player, k -> new HashMap<>())
                .put(skillKey, clock.getAsLong() + Math.round(seconds * 1000.0));
    }

    /** 남은 쿨타임(밀리초). 쿨타임 끄기 상태이거나 쿨타임이 아니면 0 */
    public long remainingMillis(UUID player, String skillKey) {
        if (disabled.contains(player)) return 0;
        Map<String, Long> m = readyAt.get(player);
        if (m == null) return 0;
        Long at = m.get(skillKey);
        if (at == null) return 0;
        long remain = at - clock.getAsLong();
        return Math.max(0, remain);
    }

    /** 남은 쿨타임(초, 올림). 사이드바/아이템 표시용 */
    public int remainingSeconds(UUID player, String skillKey) {
        return (int) Math.ceil(remainingMillis(player, skillKey) / 1000.0);
    }

    public boolean isReady(UUID player, String skillKey) {
        return remainingMillis(player, skillKey) <= 0;
    }

    /** 스킬 하나의 쿨타임을 바로 끝낸다 */
    public void clear(UUID player, String skillKey) {
        Map<String, Long> m = readyAt.get(player);
        if (m != null) m.remove(skillKey);
    }

    /** 플레이어의 모든 쿨타임을 바로 끝낸다 */
    public void clearAll(UUID player) {
        readyAt.remove(player);
    }

    /** 모든 사람(접속하지 않은 사람 포함)의 쿨타임과 쿨타임 끄기를 지운다 (새 경기) */
    public void clearEveryone() {
        readyAt.clear();
        disabled.clear();
    }

    /** 남은 쿨타임을 millis 만큼 줄인다 (음수면 늘린다) */
    public void reduce(UUID player, String skillKey, long millis) {
        Map<String, Long> m = readyAt.get(player);
        if (m == null) return;
        m.computeIfPresent(skillKey, (k, at) -> at - millis);
    }

    /** 쿨타임 끄기 (true 면 이 플레이어는 쿨타임 없이 스킬을 쓴다). 일시 상태라 정리(cleanup) 때 꺼진다 */
    public void setDisabled(UUID player, boolean off) {
        if (off) disabled.add(player);
        else disabled.remove(player);
    }

    public boolean isDisabled(UUID player) {
        return disabled.contains(player);
    }
}
