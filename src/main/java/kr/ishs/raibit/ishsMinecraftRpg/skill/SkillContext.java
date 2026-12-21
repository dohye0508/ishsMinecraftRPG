package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 액티브 스킬 한 번의 시전 정보. {@link ActiveSkillHandler#cast} 가 받는다.
 * 강제 시전(RAIBIT 백도어, 조종의 castSkill)이면 {@link #isForced()} 가 true 이고,
 * 방향을 정해 줬다면 {@link #direction()} / {@link #eyeLocation()} 이 그 방향을 돌려준다.
 */
public final class SkillContext extends ClubContext {

    private final SkillDef skill;
    private final boolean forced;
    private final Vector facing; // null 이면 플레이어가 보는 방향
    /** 이번 시전으로 사람마다 준 피해 합계 (skills.&lt;id&gt;.damage-cap 을 넘지 않게) */
    private final Map<UUID, Double> dealt = new HashMap<>();
    /** 이번 시전이 이미 때려 본 거점 (스킬 한 번은 한 거점을 한 번만) */
    private final Set<String> basesTried = new HashSet<>();
    /** 학교 안에서 쓴 스킬인지 (늦게 터지는 피해도 학교에서 쏜 것으로 본다: 사람과 거점 모두 피해 없음) */
    private final boolean castAtSchool;

    SkillContext(SkillService service, Player caster, PlayerData data, ClubSkillFile file, SkillDef skill,
                 boolean forced, Vector facing) {
        super(service, caster, data, file);
        this.skill = skill;
        this.forced = forced;
        this.facing = facing == null || facing.lengthSquared() < 1e-9 ? null : facing.clone().normalize();
        var f = service.plugin().festival();
        this.castAtSchool = f != null && f.atSchool(caster.getLocation());
    }

    /** 학교 안에서 쓴 스킬인지 */
    public boolean castAtSchool() {
        return castAtSchool;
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

    /**
     * 스킬 피해. damage-cap 이 있으면 이번 시전으로 target 에게 준 피해 합계가 그 값을 넘지 않게 자른다
     * (여러 번 맞히는 스킬, 포탑처럼 오래 남는 스킬도 한 번 쓴 것으로 센다). 피해가 들어가면 hit-effects 를 건다.
     */
    @Override
    public boolean damage(Player target, double amount) {
        if (castAtSchool) return false;
        double cap = skill.damageCap;
        double give = amount;
        if (cap > 0) {
            double before = dealt.getOrDefault(target.getUniqueId(), 0.0);
            give = Math.min(amount, cap - before);
            if (give <= 1e-9) return false;
        }
        double actual = service.dealDamage(player, target, give);
        if (actual <= 0) return false; // 다른 규칙이 막았다: 효과도, 흡혈도 없음
        boolean first = !dealt.containsKey(target.getUniqueId());
        dealt.merge(target.getUniqueId(), actual, Double::sum);
        if (first) service.applyHitEffects(target, skill);
        return true;
    }

    /** 이번 시전으로 target 에게 준 스킬 피해 합계 */
    public double dealtTo(Player target) {
        return dealt.getOrDefault(target.getUniqueId(), 0.0);
    }

    /** 이번 시전으로 target 에게 더 줄 수 있는 피해 (damage-cap 이 없으면 무한) */
    public double remainingCap(Player target) {
        return skill.damageCap <= 0 ? Double.MAX_VALUE : Math.max(0, skill.damageCap - dealtTo(target));
    }

    /**
     * 거점 피해: params.base-damage 가 있으면 center 에서 base-damage.radius 블록 안의 적 거점 신호기에
     * base-damage.amount 피해 (festival.yml skill-base-damage 한도, 방어 태세, 학교/참가 규칙 적용).
     * 한 번 쓴 스킬은 거점 하나를 한 번만 때린다. @return 맞은 거점 수
     */
    public int damageBases(Location center) {
        if (forced || castAtSchool || !params().has("base-damage")) return 0;
        var f = service.plugin().festival();
        if (f == null) return 0;
        SkillParams b = params().sub("base-damage");
        int amount = b.getInt("amount", 0);
        double radius = b.getDouble("radius", 6);
        if (amount <= 0 || radius <= 0) return 0;
        List<String> hit = f.siege.skillStrike(player, center, radius, amount, basesTried);
        return hit.size();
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
