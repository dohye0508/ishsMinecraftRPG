package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.skill.BuiltinSkills;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;

/** 모든 동아리 스킬 등록을 한곳에서 부른다. 새 동아리 클래스를 만들면 여기에 한 줄 추가한다. */
public final class ClubSkills {

    private ClubSkills() {}

    /** 공용(기본 제공) type 과 7개 동아리의 type 을 모두 등록한 등록부 */
    public static SkillRegistry createRegistry() {
        SkillRegistry registry = new SkillRegistry();
        registerAll(registry);
        return registry;
    }

    public static void registerAll(SkillRegistry registry) {
        BuiltinSkills.register(registry);
        LogicSkills.register(registry);
        WinSkills.register(registry);
        TntSkills.register(registry);
        LottolSkills.register(registry);
        QuasarSkills.register(registry);
        RaibitSkills.register(registry);
        PlutoniumSkills.register(registry);
    }
}
