package kr.ishs.raibit.ishsMinecraftRpg.skill;

/**
 * 스킬 피해가 들어간 상대에게 함께 거는 해로운 포션 효과 (skills/&lt;동아리&gt;.yml 의 hit-effects).
 * 한 번 쓴 스킬은 한 사람에게 한 번만 건다.
 *
 * @param effect  포션 효과 영어 이름 (SLOWNESS, WEAKNESS, BLINDNESS, POISON, WITHER, MINING_FATIGUE, GLOWING 등)
 * @param seconds 지속시간(초)
 * @param level   단계 (1 = I)
 */
public record HitEffect(String effect, double seconds, int level) {}
