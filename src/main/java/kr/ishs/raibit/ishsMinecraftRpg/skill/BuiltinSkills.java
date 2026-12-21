package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import org.bukkit.Particle;
import org.bukkit.Sound;

/**
 * 코드 없이 yml 만으로 쓸 수 있는 공용 스킬 type (예전 skills.yml 의 4가지 종류).
 * 어느 동아리 파일에서든 type 에 아래 이름을 적고 params 를 채우면 된다. 수치는 모두 params 에서 읽는다.
 *
 * <pre>
 * fireball    화염구     params: speed, damage-base, damage-per-intel, radius
 * earthquake  지진       params: radius, pulses, interval-ticks, damage-base, damage-per-str, launch-height, sound, sound-volume
 * area_burst  범위 폭발  params: radius, damage-base, damage-per-intel, particle, particle-count, particle-spread, sound, sound-volume
 * heal        회복       params: heal-base, heal-per-intel, regen-seconds, regen-level
 * </pre>
 */
public final class BuiltinSkills {

    private BuiltinSkills() {}

    public static void register(SkillRegistry r) {
        r.active("fireball", ctx -> {
            SkillParams p = ctx.params();
            double damage = p.getDouble("damage-base", 10) + ctx.data().getIntel() * p.getDouble("damage-per-intel", 0);
            SkillEffects.launchFireball(ctx, p.getDouble("speed", 1.0), damage, p.getDouble("radius", 2.5));
            return true;
        });

        r.active("earthquake", ctx -> {
            SkillParams p = ctx.params();
            double damage = p.getDouble("damage-base", 10) + ctx.data().getStr() * p.getDouble("damage-per-str", 0);
            SkillEffects.earthquake(ctx, p.getDouble("radius", 5), p.getInt("pulses", 5), p.getInt("interval-ticks", 10),
                    damage, p.getDouble("launch-height", 1.0),
                    p.getConstant(Sound.class, "sound", "ENTITY_GENERIC_EXPLODE"), (float) p.getDouble("sound-volume", 1.0));
            return true;
        });

        r.active("area_burst", ctx -> {
            SkillParams p = ctx.params();
            double damage = p.getDouble("damage-base", 15) + ctx.data().getIntel() * p.getDouble("damage-per-intel", 0);
            SkillEffects.areaBurst(ctx, ctx.player().getLocation(), p.getDouble("radius", 7), damage,
                    p.getConstant(Particle.class, "particle", "CRIT"), p.getInt("particle-count", 50),
                    p.getDouble("particle-spread", 3),
                    p.getConstant(Sound.class, "sound", "ENTITY_GENERIC_EXPLODE"), (float) p.getDouble("sound-volume", 1.0));
            return true;
        });

        r.active("heal", ctx -> {
            SkillParams p = ctx.params();
            double amount = p.getDouble("heal-base", 10) + ctx.data().getIntel() * p.getDouble("heal-per-intel", 0);
            double healed = SkillEffects.healWithRegen(ctx, ctx.player(), amount,
                    p.getTicks("regen-seconds", 0), p.getInt("regen-level", 1));
            Messages.send(ctx.player(), "skill.heal", "amount", (int) Math.round(healed));
            return true;
        });
    }
}
