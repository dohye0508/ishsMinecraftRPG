package kr.ishs.raibit.ishsMinecraftRpg.skill;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * 플레이어가 핫바에 받는 스킬 배치 계산 (서버 없이 테스트 가능한 순수 계산).
 * 같은 칸(slot)의 스킬은 등급 순서(같으면 파일 순서)로 묶인다. 같은 칸 전환(Shift+우클릭)은 스태프 키트만 쓴다.
 */
public final class SkillLoadout {

    private SkillLoadout() {}

    /**
     * 칸 번호 → 그 칸의 스킬 목록.
     *
     * @param skills     키트의 스킬 (파일 순서)
     * @param unlocked   지금 쓸 수 있는 스킬인지 (경기 시간 해금)
     * @param showLocked true 면 아직 잠긴 스킬도 포함
     */
    public static Map<Integer, List<SkillDef>> group(Collection<SkillDef> skills, Predicate<SkillDef> unlocked,
                                                     boolean showLocked) {
        List<SkillDef> ordered = new ArrayList<>(skills);
        // 안정 정렬이므로 같은 등급이면 파일 순서가 유지된다 (등급 없는 스킬은 앞)
        ordered.sort(Comparator.comparingInt(s -> s.tier == null ? -1 : s.tier.ordinal()));
        Map<Integer, List<SkillDef>> out = new TreeMap<>();
        for (SkillDef s : ordered) {
            if (!showLocked && !unlocked.test(s)) continue;
            out.computeIfAbsent(s.slot, k -> new ArrayList<>()).add(s);
        }
        return out;
    }

    /** 목록에서 currentKey 다음 스킬 (마지막이면 처음으로). currentKey 가 없으면 첫 스킬 */
    public static SkillDef next(List<SkillDef> list, String currentKey) {
        if (list == null || list.isEmpty()) return null;
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).key().equals(currentKey)) return list.get((i + 1) % list.size());
        }
        return list.get(0);
    }

    /** 목록에서 key 에 해당하는 스킬, 없으면 첫 스킬 */
    public static SkillDef selectedOrFirst(List<SkillDef> list, String key) {
        if (list == null || list.isEmpty()) return null;
        for (SkillDef s : list) if (s.key().equals(key)) return s;
        return list.get(0);
    }
}
