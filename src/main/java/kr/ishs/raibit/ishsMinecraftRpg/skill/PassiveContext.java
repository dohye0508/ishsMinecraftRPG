package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import org.bukkit.entity.Player;

/** 패시브 훅 한 번의 정보. {@link PassiveSkillHandler} 의 메서드가 받는다. */
public final class PassiveContext extends ClubContext {

    private final PassiveDef passive;

    PassiveContext(SkillService service, Player player, PlayerData data, ClubSkillFile file, PassiveDef passive) {
        super(service, player, data, file);
        this.passive = passive;
    }

    /** 이 패시브의 정의 */
    public PassiveDef passive() {
        return passive;
    }

    @Override
    public SkillParams params() {
        return passive.params;
    }
}
