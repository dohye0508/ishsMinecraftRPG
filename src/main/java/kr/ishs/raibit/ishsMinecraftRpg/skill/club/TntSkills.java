package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.potion.PotionEffectTypeCategory;
import org.bukkit.util.RayTraceResult;

import java.util.ArrayList;
import java.util.List;

/**
 * TNT (화학) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/tnt.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 tnt.yml (그리고 자기 테스트)만 고친다.
 *
 * <pre>
 * tnt_fireball        화염구: 공용 화염구 (블록 피해/불 없음), 맞은 플레이어에게 피해
 * tnt_smoke           연막탄: 조준한 블록에 연막. 안의 적 플레이어에게 실명 + 어둠 (계속 갱신)
 * tnt_chain_reaction  연쇄 반응: 조준한 플레이어(없으면 블록) 위치에 여러 번 폭발 (블록 피해 없음)
 * tnt_reagent         1분 시약 찾기 (패시브): 내가 받는 이로운 포션 효과 지속시간 증가
 * </pre>
 */
public final class TntSkills {

    private TntSkills() {}

    /** 서버 시작 때 한 번 호출된다. type 이름은 "tnt_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active("tnt_fireball", TntSkills::fireball);
        registry.active("tnt_smoke", TntSkills::smoke);
        registry.active("tnt_chain_reaction", TntSkills::chainReaction);
        registry.passive("tnt_reagent", new PassiveSkillHandler() {
            @Override
            public int potionDurationTicks(PassiveContext ctx, PotionEffect effect, int ticks) {
                if (effect.getType().getCategory() != PotionEffectTypeCategory.BENEFICIAL) return ticks;
                return scaleDuration(ticks, ctx.params().getDouble("duration-multiplier", 1.5));
            }
        });
    }

    // ===== 화염구 =====

    private static boolean fireball(SkillContext ctx) {
        SkillParams p = ctx.params();
        SkillEffects.launchFireball(ctx, p.getDouble("speed", 1.2), ctx.scaled("damage"), p.getDouble("radius", 2.5));
        SkillEffects.sound(ctx.caster().getLocation(), p.getConstant(Sound.class, "sound", "ENTITY_BLAZE_SHOOT"),
                (float) p.getDouble("sound-volume", 1.0));
        return true;
    }

    // ===== 연막탄 =====

    private static boolean smoke(SkillContext ctx) {
        SkillParams p = ctx.params();
        double range = p.getDouble("range", 20);
        Location center = aimedBlock(ctx, range);
        if (center == null) {
            notifyNoSpot(ctx, range);
            return false;
        }
        double radius = p.getDouble("radius", 4);
        int durationTicks = p.getTicks("duration-seconds", 6);
        long interval = Math.max(1L, p.getTicks("pulse-seconds", 0.5));
        int pulses = pulseCount(durationTicks, interval);
        int effectTicks = p.getTicks("effect-seconds", 4);
        Particle particle = p.getConstant(Particle.class, "particle", "CAMPFIRE_COSY_SMOKE");
        int particleCount = p.getInt("particle-count", 40);

        // 효과 목록은 params.effects 아래 항목마다 type(포션 효과 이름), level(단계)
        SkillParams effects = p.sub("effects");
        List<PotionEffect> list = new ArrayList<>();
        for (String key : effects.keys()) {
            SkillParams e = effects.sub(key);
            PotionEffectType type = e.getConstant(PotionEffectType.class, "type", "BLINDNESS");
            if (type != null) list.add(new PotionEffect(type, effectTicks, Math.max(1, e.getInt("level", 1)) - 1));
        }

        double damage = ctx.scaled("damage"); // 연막 안에 있는 동안 펄스마다 (한 번 쓴 연막의 합계는 damage-cap 까지)
        SkillEffects.sound(center, p.getConstant(Sound.class, "sound", "BLOCK_FIRE_EXTINGUISH"), (float) p.getDouble("sound-volume", 1.0));
        ctx.send("smoke-cast");
        ctx.repeat(0L, interval, pulses, i -> {
            Player caster = ctx.caster();
            if (!caster.isOnline() || caster.getWorld() != center.getWorld()) return;
            SkillEffects.particle(center, particle, particleCount, radius / 2);
            if (ctx.castAtSchool()) return; // 학교에서 쓴 연막은 보이기만 하고 아무에게도 걸리지 않는다
            for (Player t : ctx.targets().hostilesInRadius(caster, center, radius)) {
                for (PotionEffect pe : list) t.addPotionEffect(pe);
                if (damage > 0) ctx.damage(t, damage);
            }
        });
        return true;
    }

    // ===== 연쇄 반응 =====

    private static boolean chainReaction(SkillContext ctx) {
        SkillParams p = ctx.params();
        double range = p.getDouble("range", 25);
        Player target = ctx.crosshairTarget(range);
        Location center = target != null ? target.getLocation() : aimedBlock(ctx, range);
        if (center == null) {
            notifyNoSpot(ctx, range);
            return false;
        }
        double radius = p.getDouble("radius", 4);
        double damage = ctx.scaled("damage"); // 폭발마다 (한 사람이 받는 합계는 damage-cap 까지)
        int explosions = Math.max(1, p.getInt("explosions", 3));
        long interval = Math.max(1L, p.getTicks("interval-seconds", 0.5));
        Particle particle = p.getConstant(Particle.class, "particle", "EXPLOSION_EMITTER");
        int particleCount = p.getInt("particle-count", 1);
        Sound sound = p.getConstant(Sound.class, "sound", "ENTITY_GENERIC_EXPLODE");
        float volume = (float) p.getDouble("sound-volume", 1.0);

        ctx.send("chain-cast");
        ctx.repeat(0L, interval, explosions, i -> {
            Player caster = ctx.caster();
            if (!caster.isOnline() || caster.getWorld() != center.getWorld()) return;
            // 폭발 효과만 내고 실제 폭발은 만들지 않는다 (블록 피해 없음, 플레이어에게만 피해)
            SkillEffects.areaBurst(ctx, center, radius, damage, particle, particleCount, radius / 4, sound, volume);
            ctx.damageBases(center); // 거점은 한 번만 맞는다
        });
        return true;
    }

    // ===== 도움 함수 =====

    /** 스킬 방향으로 range 안에서 처음 닿는 블록 표면 위치. 없으면 null */
    private static Location aimedBlock(SkillContext ctx, double range) {
        Location eye = ctx.eyeLocation();
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, ctx.direction(), range, FluidCollisionMode.NEVER, true);
        if (hit == null || hit.getHitBlock() == null) return null;
        return hit.getHitPosition().toLocation(eye.getWorld());
    }

    private static void notifyNoSpot(SkillContext ctx, double range) {
        if (!ctx.isForced()) Messages.send(ctx.caster(), "skill.no-target", "range", SkillService.format(range));
    }

    /** 지속시간(틱) 동안 interval 틱마다 한 번씩 몇 번 실행하는지 (처음 0틱 포함, 최소 1번) */
    static int pulseCount(int durationTicks, long intervalTicks) {
        if (durationTicks <= 0) return 1;
        return (int) Math.max(1, (durationTicks + intervalTicks - 1) / Math.max(1, intervalTicks));
    }

    /** 포션 지속시간(틱)에 배율을 곱한다 (반올림, 1틱 이상이던 효과는 1틱 이상 유지) */
    static int scaleDuration(int ticks, double multiplier) {
        if (ticks <= 0 || multiplier <= 0) return ticks;
        return (int) Math.max(1, Math.round(ticks * multiplier));
    }
}
