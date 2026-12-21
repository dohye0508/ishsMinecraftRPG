package kr.ishs.raibit.ishsMinecraftRpg.skill;

/**
 * 액티브 스킬 동작. yml 의 type 이름으로 {@link SkillRegistry#active} 에 등록한다.
 *
 * <p>프레임워크가 동아리/레벨/안전 구역/침묵/빙결/쿨타임/마나를 모두 확인한 뒤에 호출한다.
 * true 를 돌려주면 그때 마나를 소모하고 쿨타임을 시작한다. 대상이 없는 등 발동하지 않았으면
 * (필요하면 안내 문구를 보낸 뒤) false 를 돌려준다. 이때는 마나와 쿨타임이 그대로다.</p>
 */
@FunctionalInterface
public interface ActiveSkillHandler {

    /** @return 실제로 발동했으면 true (마나 소모 + 쿨타임 시작) */
    boolean cast(SkillContext ctx);
}
