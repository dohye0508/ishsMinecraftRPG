package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;

/**
 * 패시브 동작. yml 의 type 이름으로 {@link SkillRegistry#passive} 에 등록한다.
 * 필요한 메서드만 골라 구현하면 된다 (나머지는 아무 일도 하지 않는 기본 구현).
 *
 * <p>모든 훅은 그 패시브가 적용되는 플레이어(그 키트를 쓰고, 관전·탈락·인증 전이 아닌 사람)에 대해서만 불린다.
 * {@code ctx.player()} 가 패시브를 가진 플레이어다.</p>
 */
public interface PassiveSkillHandler {

    /** 1초마다 */
    default void onTick(PassiveContext ctx) {}

    /**
     * 이 플레이어가 다른 플레이어에게 피해를 줄 때 (근접, 투사체, 스킬 모두). 바뀐 피해량을 돌려준다.
     * 이미 취소된 피해(같은 동아리, 안전 구역 등)에는 불리지 않는다.
     */
    default double onDamageDealt(PassiveContext ctx, Player victim, double damage, EntityDamageByEntityEvent event) {
        return damage;
    }

    /** 이 플레이어가 다른 플레이어에게 피해를 받을 때. 바뀐 피해량을 돌려준다. */
    default double onDamageTaken(PassiveContext ctx, Player attacker, double damage, EntityDamageByEntityEvent event) {
        return damage;
    }

    /** 이 플레이어의 스킬 쿨타임 배율 (1.0 = 그대로, 0.8 = 20% 짧게). 여러 패시브의 배율은 곱해진다 */
    default double cooldownMultiplier(PassiveContext ctx, SkillDef skill) {
        return 1.0;
    }

    /** 이 플레이어의 초당 마나 재생 배율 (1.0 = 그대로). 여러 패시브의 배율은 곱해진다 */
    default double manaRegenMultiplier(PassiveContext ctx) {
        return 1.0;
    }

    /**
     * 이 플레이어가 포션 효과를 새로 받을 때 지속시간(틱)을 바꾼다. 바뀐 틱을 돌려준다.
     * 무한 지속(-1) 효과에는 불리지 않는다. 0 이하를 돌려주면 그 효과를 받지 않는다.
     */
    default int potionDurationTicks(PassiveContext ctx, PotionEffect effect, int ticks) {
        return ticks;
    }
}
