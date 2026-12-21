package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import com.destroystokyo.paper.ParticleBuilder;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.quasar.WarpPath;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.concurrent.ThreadLocalRandom;

/**
 * QUASAR (천문학) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/quasar.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 quasar.yml (그리고 자기 테스트)만 고친다.
 *
 * <ul>
 *   <li>quasar_starlight: 조준선 광선 저격 (단일 대상)</li>
 *   <li>quasar_warp: 보는 방향으로 가장 먼 안전한 곳까지 순간이동 (벽은 통과하지 못함)</li>
 *   <li>quasar_meteor: 조준한 곳 주변에 유성 여러 개를 떨어뜨림 (블록 피해 없음)</li>
 *   <li>quasar_lens (패시브): 멀리 있는 적 플레이어를 이 플레이어에게만 보이는 파티클로 표시</li>
 * </ul>
 */
public final class QuasarSkills {

    private QuasarSkills() {}

    /** 서버 시작 때 한 번 호출된다. type 이름은 "quasar_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active("quasar_starlight", QuasarSkills::starlight);
        registry.active("quasar_warp", QuasarSkills::warp);
        registry.active("quasar_meteor", QuasarSkills::meteor);
        registry.passive("quasar_lens", new PassiveSkillHandler() {
            @Override
            public void onTick(PassiveContext ctx) {
                lens(ctx);
            }
        });
    }

    /** 기본 피해량 + 지능 x 배율 */
    public static double intelDamage(double base, double perIntel, int intel) {
        return base + perIntel * intel;
    }

    // ===== 별빛 저격 =====

    private static boolean starlight(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        Player target = ctx.crosshairTargetOrNotify(p.getDouble("range", 30));
        if (target == null) return false;
        double damage = intelDamage(p.getDouble("damage-base", 12), p.getDouble("damage-per-intel", 2.5), ctx.data().getIntel());

        Location from = ctx.eyeLocation().add(ctx.direction().multiply(0.5));
        Location to = target.getLocation().add(0, target.getHeight() / 2, 0);
        line(from, to, p.getConstant(Particle.class, "particle", "END_ROD"), p.getDouble("particle-spacing", 0.3));
        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "sound", "BLOCK_AMETHYST_BLOCK_CHIME"),
                (float) p.getDouble("sound-volume", 1.0));
        SkillEffects.sound(to, p.getConstant(Sound.class, "hit-sound", "ENTITY_FIREWORK_ROCKET_BLAST"),
                (float) p.getDouble("sound-volume", 1.0));

        if (ctx.damage(target, damage)) {
            ctx.send("starlight-hit", "target", target.getName(), "damage", SkillService.format(round1(damage)));
        }
        return true;
    }

    // ===== 워프 =====

    private static boolean warp(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        World world = caster.getWorld();
        Location eye = ctx.eyeLocation();
        Vector dir = ctx.direction();
        double eyeHeight = caster.getEyeLocation().getY() - caster.getLocation().getY();

        WarpPath.Spot spot = WarpPath.find(TerrainSafety.worldProbe(world), eye.getX(), eye.getY(), eye.getZ(),
                dir.getX(), dir.getY(), dir.getZ(), p.getDouble("distance", 15), eyeHeight,
                p.getDouble("step", 0.25), p.getDouble("min-distance", 1.5), world.getMinHeight(), p.getInt("max-drop", 4));
        if (spot == null) {
            if (!ctx.isForced()) ctx.send("warp-no-space");
            return false;
        }

        Location origin = caster.getLocation();
        Location dest = new Location(world, spot.x() + 0.5, spot.y(), spot.z() + 0.5, origin.getYaw(), origin.getPitch());
        Particle particle = p.getConstant(Particle.class, "particle", "REVERSE_PORTAL");
        int count = p.getInt("particle-count", 40);
        Sound sound = p.getConstant(Sound.class, "sound", "ENTITY_ENDERMAN_TELEPORT");
        float volume = (float) p.getDouble("sound-volume", 1.0);

        double spread = p.getDouble("particle-spread", 0.4);
        SkillEffects.particle(origin.clone().add(0, 1, 0), particle, count, spread);
        SkillEffects.sound(origin, sound, volume);
        caster.setVelocity(new Vector());
        caster.setFallDistance(0f);
        if (!caster.teleport(dest)) return false;
        SkillEffects.particle(dest.clone().add(0, 1, 0), particle, count, spread);
        SkillEffects.sound(dest, sound, volume);
        return true;
    }

    // ===== 유성우 =====

    private static boolean meteor(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        World world = caster.getWorld();
        double range = p.getDouble("range", 30);

        // 조준한 적이 있으면 그 발밑, 없으면 조준선이 닿은 블록
        Location center;
        Player aimed = ctx.crosshairTarget(range);
        if (aimed != null) {
            center = aimed.getLocation();
        } else {
            RayTraceResult hit = world.rayTraceBlocks(ctx.eyeLocation(), ctx.direction(), range, FluidCollisionMode.NEVER, true);
            if (hit == null) {
                if (!ctx.isForced()) ctx.send("meteor-no-ground", "range", SkillService.format(range));
                return false;
            }
            center = hit.getHitPosition().toLocation(world);
        }

        double areaRadius = p.getDouble("area-radius", 6);
        int count = Math.max(1, p.getInt("count", 8));
        int totalTicks = p.getTicks("duration-seconds", 4);
        long interval = Math.max(1L, totalTicks / count);
        int fallTicks = Math.max(1, p.getTicks("fall-seconds", 0.5));
        double fallHeight = p.getDouble("fall-height", 20);
        double slant = p.getDouble("fall-slant", 0.3);
        double trailSpacing = p.getDouble("trail-spacing", 0.5);
        double impactRadius = p.getDouble("impact-radius", 2);
        double damage = intelDamage(p.getDouble("damage-base", 8), p.getDouble("damage-per-intel", 1.5), ctx.data().getIntel());
        Particle trail = p.getConstant(Particle.class, "trail-particle", "FLAME");
        Particle impact = p.getConstant(Particle.class, "impact-particle", "EXPLOSION");
        int impactCount = p.getInt("impact-particle-count", 3);
        double impactSpread = p.getDouble("impact-particle-spread", 0.5);
        Sound impactSound = p.getConstant(Sound.class, "impact-sound", "ENTITY_GENERIC_EXPLODE");
        float volume = (float) p.getDouble("sound-volume", 1.0);

        ctx.send("meteor-start");
        SkillEffects.sound(center, p.getConstant(Sound.class, "start-sound", "BLOCK_BEACON_ACTIVATE"), volume);

        ctx.repeat(0L, interval, count, i -> {
            if (!caster.isOnline() || !world.equals(caster.getWorld())) return;
            double[] off = randomInDisc(areaRadius, ThreadLocalRandom.current().nextDouble(), ThreadLocalRandom.current().nextDouble());
            Location land = groundBelow(world, center.getX() + off[0], center.getY(), center.getZ() + off[1], fallHeight);
            Location sky = land.clone().add(fallHeight * slant, fallHeight, 0);
            Vector stepVec = land.toVector().subtract(sky.toVector()).multiply(1.0 / fallTicks);
            Location pos = sky.clone();
            ctx.repeat(0L, 1L, fallTicks, tick -> {
                Location next = pos.clone().add(stepVec);
                line(pos, next, trail, trailSpacing);
                pos.add(stepVec);
                if (tick == fallTicks - 1) {
                    SkillEffects.particle(land, impact, impactCount, impactSpread);
                    SkillEffects.sound(land, impactSound, volume);
                    if (!caster.isOnline()) return;
                    for (Player t : ctx.targets().hostilesInRadius(caster, land, impactRadius)) ctx.damage(t, damage);
                }
            });
        });
        return true;
    }

    /** 반지름 r 원 안의 고른 점 (u, v 는 0~1 난수). [x, z] */
    public static double[] randomInDisc(double r, double u, double v) {
        double dist = r * Math.sqrt(u);
        double angle = v * Math.PI * 2;
        return new double[]{dist * Math.cos(angle), dist * Math.sin(angle)};
    }

    /** (x, z) 에서 하늘(y + fallHeight)부터 아래로 내려가 처음 닿는 블록 윗면. 없으면 y 그대로 */
    private static Location groundBelow(World world, double x, double y, double z, double fallHeight) {
        double top = Math.min(y + fallHeight, world.getMaxHeight() - 1);
        Location start = new Location(world, x, top, z);
        RayTraceResult r = world.rayTraceBlocks(start, new Vector(0, -1, 0), top - world.getMinHeight(), FluidCollisionMode.NEVER, true);
        return r == null ? new Location(world, x, y, z) : r.getHitPosition().toLocation(world);
    }

    // ===== 렌즈 닦기 (패시브) =====

    private static void lens(PassiveContext ctx) {
        Player owner = ctx.player();
        if (!owner.isOnline() || owner.isDead()) return;
        SkillParams p = ctx.params();
        double min = p.getDouble("min-distance", 20);
        double max = p.getDouble("max-distance", 50);
        Particle particle = p.getConstant(Particle.class, "particle", "END_ROD");
        if (particle == null || particle.getDataType() != Void.class) return;
        int points = Math.max(1, p.getInt("points", 5));
        int count = Math.max(1, p.getInt("particle-count", 2));
        double spread = p.getDouble("particle-spread", 0.15);
        double extraHeight = p.getDouble("column-extra-height", 0.4);
        double min2 = min * min, max2 = max * max;
        Location eye = owner.getLocation();
        for (Player t : owner.getWorld().getPlayers()) {
            double d2 = t.getLocation().distanceSquared(eye);
            if (d2 < min2 || d2 > max2 || !ctx.targets().isHostileTarget(owner, t)) continue;
            // 발부터 머리 위까지 세로 기둥. receivers(owner) 라서 이 플레이어에게만 보인다. force 로 먼 거리에서도 보이게 한다
            Location base = t.getLocation();
            double h = t.getHeight() + extraHeight;
            for (int k = 0; k < points; k++) {
                Location at = base.clone().add(0, h * k / Math.max(1, points - 1), 0);
                new ParticleBuilder(particle).location(at).count(count).offset(spread, spread / 3, spread).extra(0)
                        .receivers(owner).force(true).spawn();
            }
        }
    }

    // ===== 도우미 =====

    /** from 에서 to 까지 spacing 간격으로 파티클 선 (데이터가 필요 없는 파티클만) */
    private static void line(Location from, Location to, Particle particle, double spacing) {
        World w = from.getWorld();
        if (w == null || particle == null || particle.getDataType() != Void.class) return;
        Vector d = to.toVector().subtract(from.toVector());
        double len = d.length();
        if (len < 1e-6) return;
        int steps = (int) Math.ceil(len / Math.max(0.05, spacing));
        for (int i = 0; i <= steps; i++) {
            Location at = from.clone().add(d.clone().multiply((double) i / steps));
            w.spawnParticle(particle, at, 1, 0, 0, 0, 0);
        }
    }

    private static double round1(double v) {
        return Math.round(v * 10) / 10.0;
    }
}
