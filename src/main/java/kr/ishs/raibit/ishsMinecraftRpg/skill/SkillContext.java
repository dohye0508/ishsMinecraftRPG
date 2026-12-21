package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

/**
 * 액티브 스킬 한 번의 시전 정보. {@link ActiveSkillHandler#cast} 가 받는다.
 * 강제 시전(RAIBIT 백도어, 조종의 castSkill)이면 {@link #isForced()} 가 true 이고,
 * 방향을 정해 줬다면 {@link #direction()} / {@link #eyeLocation()} 이 그 방향을 돌려준다.
 */
public final class SkillContext extends ClubContext {

    private final SkillDef skill;
    private final boolean forced;
    private final Vector facing; // null 이면 플레이어가 보는 방향

    SkillContext(SkillService service, Player caster, PlayerData data, ClubSkillFile file, SkillDef skill,
                 boolean forced, Vector facing) {
        super(service, caster, data, file);
        this.skill = skill;
        this.forced = forced;
        this.facing = facing == null || facing.lengthSquared() < 1e-9 ? null : facing.clone().normalize();
    }

    /** 시전자 (= player()) */
    public Player caster() {
        return player;
    }

    /** 쓰는 스킬의 정의 (name, mana, cooldown 등) */
    public SkillDef skill() {
        return skill;
    }

    @Override
    public SkillParams params() {
        return skill.params;
    }

    /** 쿨타임/마나를 무시한 강제 시전인지 */
    public boolean isForced() {
        return forced;
    }

    /** 스킬 방향 (단위 벡터). 강제 방향이 있으면 그것, 없으면 시전자가 보는 방향 */
    public Vector direction() {
        return facing != null ? facing.clone() : player.getEyeLocation().getDirection();
    }

    /** 눈 위치 + 스킬 방향 */
    public Location eyeLocation() {
        Location eye = player.getEyeLocation();
        if (facing != null) eye.setDirection(facing);
        return eye;
    }

    /** 조준선(눈 위치 + 스킬 방향)으로 range 블록 안의 첫 정당한 대상. 없으면 null */
    public Player crosshairTarget(double range) {
        return targets().crosshair(player, eyeLocation(), direction(), range);
    }

    /** crosshairTarget 과 같고, 대상이 없으면 messages.yml 의 skill.no-target 을 보낸다 (강제 시전이면 보내지 않음) */
    public Player crosshairTargetOrNotify(double range) {
        Player t = crosshairTarget(range);
        if (t == null && !forced) Messages.send(player, "skill.no-target", "range", SkillService.format(range));
        return t;
    }
}
