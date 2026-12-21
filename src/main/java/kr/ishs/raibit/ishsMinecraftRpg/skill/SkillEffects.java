package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 여러 동아리가 다시 쓸 수 있는 스킬 효과 모음 (예전 4가지 스킬 종류를 옮겨 온 것).
 * 모든 피해는 정당한 대상(플레이어만, 같은 동아리/면역/안전 구역 제외)에게만 들어가고, 블록은 부서지지 않는다.
 */
public final class SkillEffects {

    private SkillEffects() {}

    private static NamespacedKey fireballOwner;
    private static NamespacedKey fireballDamage;
    private static NamespacedKey fireballRadius;
    private static NamespacedKey fireballSkill;
    private static NamespacedKey fireballSchool;

    /** 플러그인이 켜질 때 한 번 */
    public static void init(Plugin plugin) {
        fireballOwner = new NamespacedKey(plugin, "skill_fireball_owner");
        fireballDamage = new NamespacedKey(plugin, "skill_fireball_damage");
        fireballRadius = new NamespacedKey(plugin, "skill_fireball_radius");
        fireballSkill = new NamespacedKey(plugin, "skill_fireball_skill");
        fireballSchool = new NamespacedKey(plugin, "skill_fireball_school");
    }

    // ===== 효과음 / 파티클 =====

    public static void sound(Location at, Sound sound, float volume) {
        if (sound != null && at.getWorld() != null) at.getWorld().playSound(at, sound, volume, 1.0f);
    }

    /** 데이터가 필요 없는 파티클만 (필요한 파티클이면 아무것도 하지 않음) */
    public static void particle(Location at, Particle particle, int count, double spread) {
        if (particle == null || at.getWorld() == null || particle.getDataType() != Void.class) return;
        at.getWorld().spawnParticle(particle, at, Math.max(1, count), spread, spread, spread, 0.1);
    }

    // ===== 범위 폭발 =====

    /**
     * center 주변 radius 블록 안의 정당한 대상 모두에게 damage 피해. 파티클/효과음(null 가능)을 낸다.
     * @return 실제로 피해를 받은 플레이어
     */
    public static List<Player> areaBurst(ClubContext ctx, Location center, double radius, double damage,
                                         Particle particle, int particleCount, double particleSpread,
                                         Sound sound, float volume) {
        particle(center, particle, particleCount, particleSpread);
        sound(center, sound, volume);
        List<Player> hit = new ArrayList<>();
        for (Player t : ctx.targets().hostilesInRadius(ctx.player(), center, radius)) {
            if (ctx.damage(t, damage)) hit.add(t);
        }
        return hit;
    }

    // ===== 지진 =====

    /**
     * 시전자 주변을 pulses 번(interval 틱 간격) 내려쳐, 매번 radius 안의 정당한 대상에게 damagePerPulse 피해를 주고
     * launchHeight 만큼 위로 띄운다 (수평으로는 밀지 않으며 지형 안전 규칙을 따른다). 시전자가 정리되면 함께 멈춘다.
     */
    public static void earthquake(ClubContext ctx, double radius, int pulses, long intervalTicks, double damagePerPulse,
                                  double launchHeight, Sound sound, float volume) {
        sound(ctx.player().getLocation(), sound, volume);
        ctx.repeat(0L, Math.max(1L, intervalTicks), Math.max(1, pulses), i -> {
            Player caster = ctx.player();
            if (!caster.isOnline() || caster.isDead()) return;
            for (Player t : ctx.targets().hostilesInRadius(caster, caster.getLocation(), radius)) {
                if (ctx.damage(t, damagePerPulse) && launchHeight > 0) {
                    ctx.status().push(t, new Vector(0, launchHeight, 0));
                }
            }
        });
    }

    // ===== 회복 =====

    /**
     * target 의 커스텀 HP 를 amount 회복하고, regenTicks 가 0 보다 크면 재생 효과(regenLevel 단계, 1부터)를 준다.
     * @return 실제 회복량
     */
    public static double healWithRegen(ClubContext ctx, Player target, double amount, int regenTicks, int regenLevel) {
        double healed = ctx.heal(target, amount);
        if (regenTicks > 0) {
            target.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, regenTicks, Math.max(1, regenLevel) - 1));
        }
        return healed;
    }

    // ===== 화염구 =====

    /**
     * 시전자가 스킬 방향으로 화염구를 쏜다. 맞으면 radius 블록 안의 정당한 대상에게 damage 피해를 준다.
     * 블록을 부수거나 불을 붙이지 않고, 몹이나 아군에게는 피해가 없다. 튕겨 낼 수 없다.
     */
    public static Fireball launchFireball(SkillContext ctx, double speed, double damage, double radius) {
        Player caster = ctx.caster();
        Vector dir = ctx.direction().multiply(Math.max(0.1, speed));
        Location spawn = ctx.eyeLocation().add(ctx.direction().multiply(1.0));
        Fireball fb = caster.getWorld().spawn(spawn, Fireball.class, f -> {
            f.setShooter(caster);
            f.setDirection(dir);
            f.setVelocity(dir);
            f.setIsIncendiary(false);
            f.setYield(0f);
            PersistentDataContainer pdc = f.getPersistentDataContainer();
            pdc.set(fireballOwner, PersistentDataType.STRING, caster.getUniqueId().toString());
            pdc.set(fireballDamage, PersistentDataType.DOUBLE, damage);
            pdc.set(fireballRadius, PersistentDataType.DOUBLE, radius);
            pdc.set(fireballSkill, PersistentDataType.STRING, ctx.skill().key());
            if (ctx.castAtSchool()) pdc.set(fireballSchool, PersistentDataType.BYTE, (byte) 1);
        });
        ctx.track(fb);
        // 너무 멀리 날아가면 사라지게 한다 (10초)
        ctx.runLater(200L, () -> {
            if (fb.isValid()) fb.remove();
        });
        return fb;
    }

    /** 스킬 화염구인지 */
    public static boolean isSkillFireball(org.bukkit.entity.Entity e) {
        return fireballOwner != null && e instanceof Fireball
                && e.getPersistentDataContainer().has(fireballOwner, PersistentDataType.STRING);
    }

    /** 스킬 화염구가 맞았을 때 SkillListener 가 부른다: 폭발 효과 + 범위 피해 */
    static void explodeFireball(SkillService service, Fireball fb) {
        PersistentDataContainer pdc = fb.getPersistentDataContainer();
        String owner = pdc.get(fireballOwner, PersistentDataType.STRING);
        Double damage = pdc.get(fireballDamage, PersistentDataType.DOUBLE);
        Double radius = pdc.get(fireballRadius, PersistentDataType.DOUBLE);
        SkillDef def = SkillConfig.skill(pdc.get(fireballSkill, PersistentDataType.STRING));
        Location at = fb.getLocation();
        fb.remove();
        particle(at, Particle.EXPLOSION, 1, 0);
        sound(at, Sound.ENTITY_GENERIC_EXPLODE, 1.0f);
        if (owner == null || damage == null || radius == null || pdc.has(fireballSchool, PersistentDataType.BYTE)) return;
        Player caster;
        try {
            caster = org.bukkit.Bukkit.getPlayer(UUID.fromString(owner));
        } catch (IllegalArgumentException e) {
            return;
        }
        if (caster == null) return;
        // 화염구는 한 사람을 한 번만 맞힌다. damage-cap 과 hit-effects 를 따른다
        double give = def != null && def.damageCap > 0 ? Math.min(damage, def.damageCap) : damage;
        for (Player t : service.targets().hostilesInRadius(caster, at, radius)) {
            if (service.damage(caster, t, give) && def != null) service.applyHitEffects(t, def);
        }
    }
}
