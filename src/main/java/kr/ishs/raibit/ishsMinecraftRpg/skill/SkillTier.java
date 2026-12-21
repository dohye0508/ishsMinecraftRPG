package kr.ishs.raibit.ishsMinecraftRpg.skill;

import java.util.Locale;

/**
 * 동아리 스킬의 등급. 축제 동아리는 등급마다 스킬이 하나씩 있고, 경기 시작 뒤 지난 시간으로 차례로 풀린다
 * (config.yml 의 skills.tiers). 등급이 없는 스킬(스태프 키트)은 언제나 쓸 수 있다.
 */
public enum SkillTier {
    /** 기본기: 경기 시작부터 */
    BASIC("basic"),
    /** 특수기 */
    SIGNATURE("signature"),
    /** 궁극기 */
    ULTIMATE("ultimate");

    /** yml 에 적는 이름 */
    public final String id;

    SkillTier(String id) {
        this.id = id;
    }

    /** yml 의 tier 값 (대소문자 무시). 모르는 값이면 null */
    public static SkillTier parse(String text) {
        if (text == null) return null;
        String t = text.trim().toLowerCase(Locale.ROOT);
        for (SkillTier tier : values()) if (tier.id.equals(t)) return tier;
        return null;
    }
}
