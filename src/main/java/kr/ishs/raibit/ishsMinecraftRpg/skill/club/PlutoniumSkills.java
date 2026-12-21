package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PLUTONIUM (공학) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/plutonium.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 plutonium.yml (그리고 자기 테스트)만 고친다.
 *
 * <ul>
 *   <li>plutonium_heavy_armor: 저항 + 구속 효과 (단단하지만 느려짐)</li>
 *   <li>plutonium_turret: 시전자 자리에 포탑(블록 디스플레이, 충돌/AI 없음)을 세워 가까운 적을 일정 간격으로 광선 사격. 시전자당 1개</li>
 *   <li>plutonium_reactor: 카운트다운 뒤 시전자 주변 대폭발 (블록 피해 없음, 시전자/아군 피해 없음)</li>
 *   <li>plutonium_day (패시브): 정해진 날짜(플루의 날)에 플레이어 대상 피해 증가 + 신속</li>
 * </ul>
 */
public final class PlutoniumSkills {

    private PlutoniumSkills() {}

    /** 시전자 UUID → 지금 서 있는 포탑 (시전자당 1개) */
    private static final Map<UUID, Turret> TURRETS = new ConcurrentHashMap<>();
    /** 플루의 날 안내를 이미 보낸 날짜 (플레이어별, 하루 한 번) */
    private static final Map<UUID, LocalDate> ANNOUNCED = new ConcurrentHashMap<>();

    /** 서버 시작 때 한 번 호출된다. type 이름은 "plutonium_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active("plutonium_heavy_armor", PlutoniumSkills::heavyArmor);
        registry.active("plutonium_turret", PlutoniumSkills::turret);
        registry.active("plutonium_reactor", PlutoniumSkills::reactor);
        registry.passive("plutonium_day", new PassiveSkillHandler() {
            @Override
            public void onTick(PassiveContext ctx) {
                pluDayTick(ctx);
            }

            @Override
            public double onDamageDealt(PassiveContext ctx, Player victim, double damage, EntityDamageByEntityEvent event) {
                if (!isPluDay(ctx.params(), LocalDate.now())) return damage;
                return damage * ctx.params().getDouble("damage-multiplier", 1.2);
            }
        });
        // 포탑 기록 정리 (엔티티/작업 자체는 프레임워크가 주인 정리 때 지우지만, 기록과 남은 것을 확실히 지운다)
        registry.cleanup(p -> {
            removeTurret(p.getUniqueId());
            ANNOUNCED.remove(p.getUniqueId());
        }, () -> {
            for (UUID id : new ArrayList<>(TURRETS.keySet())) removeTurret(id);
            ANNOUNCED.clear();
        });
    }

    /** 기본 피해량 + 힘 x 배율 */
    public static double strDamage(double base, double perStr, int str) {
        return base + perStr * str;
    }

    // ===== 중갑 모드 =====

    private static boolean heavyArmor(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        int ticks = p.getTicks("seconds", 8);
        int resistance = p.getInt("resistance-level", 2);
        int slowness = p.getInt("slowness-level", 1);
        if (resistance > 0) caster.addPotionEffect(new PotionEffect(PotionEffectType.RESISTANCE, ticks, resistance - 1));
        if (slowness > 0) caster.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, ticks, slowness - 1));
        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "sound", "ITEM_ARMOR_EQUIP_NETHERITE"),
                (float) p.getDouble("sound-volume", 1.0));
        SkillEffects.particle(caster.getLocation().add(0, 1, 0), p.getConstant(Particle.class, "particle", "CRIT"),
                p.getInt("particle-count", 20), p.getDouble("particle-spread", 0.5));
        ctx.send("heavy-armor-on", "seconds", SkillService.format(ticks / 20.0));
        return true;
    }

    // ===== 포탑 설치 =====

    /** 서 있는 포탑 하나: 보이는 엔티티들과 사격/만료 작업 */
    private record Turret(List<Entity> entities, List<BukkitTask> tasks) {
        void remove() {
            for (BukkitTask t : tasks) t.cancel();
            for (Entity e : entities) if (e.isValid()) e.remove();
        }
    }

    private static void removeTurret(UUID owner) {
        Turret old = TURRETS.remove(owner);
        if (old != null) old.remove();
    }

    private static boolean turret(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        UUID owner = caster.getUniqueId();
        World world = caster.getWorld();
        Location base = caster.getLocation();
        base.setYaw(0f);
        base.setPitch(0f);

        Material block = p.getConstant(Material.class, "block", "DISPENSER");
        if (block == null || !block.isBlock()) block = Material.DISPENSER;
        double muzzleHeight = p.getDouble("muzzle-height", 1.1);
        double range = p.getDouble("range", 12);
        int lifeTicks = p.getTicks("duration-seconds", 15);
        long interval = Math.max(1L, p.getTicks("shot-interval-seconds", 1));
        int shots = (int) (lifeTicks / interval);
        double damage = strDamage(p.getDouble("damage-base", 6), p.getDouble("damage-per-str", 1.5), ctx.data().getStr());
        Particle beam = p.getConstant(Particle.class, "beam-particle", "ELECTRIC_SPARK");
        double spacing = p.getDouble("beam-spacing", 0.3);
        Sound shotSound = p.getConstant(Sound.class, "shot-sound", "BLOCK_DISPENSER_LAUNCH");
        float volume = (float) p.getDouble("sound-volume", 1.0);

        // 시전자당 1개: 이전 포탑은 치운다
        boolean replaced = TURRETS.containsKey(owner);
        removeTurret(owner);

        // 블록 디스플레이는 모서리 기준이라 블록 가운데가 시전자 위치에 오도록 반 칸 옮긴다. 충돌/AI/피해 없음
        Material shape = block;
        BlockDisplay body = ctx.track(world.spawn(base.clone().add(-0.5, 0, -0.5), BlockDisplay.class, d -> {
            d.setBlock(shape.createBlockData());
            d.setInvulnerable(true);
            d.setPersistent(false);
        }));
        TextDisplay label = ctx.track(world.spawn(base.clone().add(0, p.getDouble("label-height", 1.5), 0), TextDisplay.class, d -> {
            d.text(LegacyComponentSerializer.legacySection().deserialize(ctx.message("turret-label", "owner", caster.getName())));
            d.setBillboard(Display.Billboard.CENTER);
            d.setInvulnerable(true);
            d.setPersistent(false);
        }));
        Location muzzle = base.clone().add(0, muzzleHeight, 0);

        List<BukkitTask> tasks = new ArrayList<>();
        Turret turret = new Turret(List.of(body, label), tasks);
        TURRETS.put(owner, turret);

        tasks.add(ctx.repeat(interval, interval, shots, i -> {
            if (!caster.isOnline() || !world.equals(caster.getWorld()) || !body.isValid()) return;
            Player target = visibleNearest(ctx, muzzle, range);
            if (target == null) return;
            Location aim = target.getLocation().add(0, target.getHeight() / 2, 0);
            line(muzzle, aim, beam, spacing);
            SkillEffects.sound(muzzle, shotSound, volume);
            ctx.damage(target, damage);
        }));
        tasks.add(ctx.runLater(lifeTicks, () -> {
            if (TURRETS.get(owner) != turret) return;
            removeTurret(owner);
            if (caster.isOnline()) ctx.send("turret-expired");
        }));

        SkillEffects.sound(base, p.getConstant(Sound.class, "place-sound", "BLOCK_ANVIL_PLACE"), volume);
        ctx.send(replaced ? "turret-replaced" : "turret-placed",
                "seconds", SkillService.format(lifeTicks / 20.0));
        return true;
    }

    /** muzzle 에서 range 안의 정당한 대상 중 블록에 가리지 않은 가장 가까운 사람 */
    private static Player visibleNearest(SkillContext ctx, Location muzzle, double range) {
        World w = muzzle.getWorld();
        for (Player t : ctx.targets().hostilesInRadius(ctx.caster(), muzzle, range)) {
            Location aim = t.getEyeLocation();
            Vector d = aim.toVector().subtract(muzzle.toVector());
            double len = d.length();
            if (len < 1e-6) return t;
            if (w.rayTraceBlocks(muzzle, d.multiply(1.0 / len), len, FluidCollisionMode.NEVER, true) == null) return t;
        }
        return null;
    }

    // ===== 원자로 과부하 =====

    private static boolean reactor(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        int countdown = Math.max(0, p.getInt("countdown-seconds", 3));
        double radius = p.getDouble("radius", 7);
        double warnRadius = p.getDouble("warn-radius", 12);
        Particle tickParticle = p.getConstant(Particle.class, "countdown-particle", "ELECTRIC_SPARK");
        int ringPoints = Math.max(4, p.getInt("ring-points", 48));
        Sound tickSound = p.getConstant(Sound.class, "countdown-sound", "BLOCK_NOTE_BLOCK_PLING");
        float volume = (float) p.getDouble("sound-volume", 1.0);

        ctx.send("reactor-start", "seconds", countdown);
        ctx.repeat(0L, 20L, countdown, i -> {
            if (!caster.isOnline() || caster.isDead()) return;
            int left = countdown - i;
            Location at = caster.getLocation();
            ring(at, radius, ringPoints, tickParticle);
            SkillEffects.sound(at, tickSound, volume);
            ctx.actionBar(caster, "reactor-countdown", "seconds", left);
            for (Player t : ctx.targets().hostilesInRadius(caster, at, warnRadius)) {
                ctx.actionBar(t, "reactor-warning", "caster", caster.getName(), "seconds", left);
            }
        });
        ctx.runLater(countdown * 20L, () -> {
            if (!caster.isOnline() || caster.isDead()) return;
            if (MapConfig.isSafeZone(caster.getLocation())) {
                ctx.send("reactor-fizzle");
                return;
            }
            double damage = strDamage(p.getDouble("damage-base", 25), p.getDouble("damage-per-str", 4), ctx.data().getStr());
            // areaBurst 는 정당한 대상(적 플레이어)에게만 피해를 준다: 시전자, 아군, 몹, 블록은 피해 없음
            List<Player> hit = SkillEffects.areaBurst(ctx, caster.getLocation(), radius, damage,
                    p.getConstant(Particle.class, "explosion-particle", "EXPLOSION_EMITTER"),
                    p.getInt("explosion-particle-count", 3), p.getDouble("explosion-particle-spread", 2),
                    p.getConstant(Sound.class, "explosion-sound", "ENTITY_GENERIC_EXPLODE"),
                    (float) p.getDouble("explosion-sound-volume", 2.0));
            ctx.send("reactor-hit", "count", hit.size());
        });
        return true;
    }

    // ===== 플루의 날 (패시브) =====

    /** 오늘이 params 의 month/day (플루의 날) 인지 */
    public static boolean isPluDay(SkillParams p, LocalDate today) {
        return isPluDay(today, p.getInt("month", 9), p.getInt("day", 4));
    }

    /** today 가 month 월 day 일인지 */
    public static boolean isPluDay(LocalDate today, int month, int day) {
        return today.getMonthValue() == month && today.getDayOfMonth() == day;
    }

    private static void pluDayTick(PassiveContext ctx) {
        Player p = ctx.player();
        LocalDate today = LocalDate.now();
        if (!p.isOnline() || p.isDead() || !isPluDay(ctx.params(), today)) return;
        if (!today.equals(ANNOUNCED.put(p.getUniqueId(), today))) ctx.send("plu-day-start");

        int level = ctx.params().getInt("speed-level", 1);
        if (level <= 0) return;
        // 패시브는 1초(20틱)마다 불리므로, 끊기지 않게 효과 시간은 최소 1초보다 길어야 한다
        int refresh = Math.max(21, ctx.params().getTicks("speed-refresh-seconds", 3));
        PotionEffect cur = p.getPotionEffect(PotionEffectType.SPEED);
        // 다른 곳에서 받은 더 센/더 긴 신속은 덮어쓰지 않는다
        if (cur != null && (cur.getAmplifier() > level - 1 || cur.getDuration() > refresh || cur.isInfinite())) return;
        p.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, refresh, level - 1, true, false, true));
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
            w.spawnParticle(particle, from.clone().add(d.clone().multiply((double) i / steps)), 1, 0, 0, 0, 0);
        }
    }

    /** center 둘레 반지름 radius 의 원 (폭발 범위 표시) */
    private static void ring(Location center, double radius, int points, Particle particle) {
        World w = center.getWorld();
        if (w == null || particle == null || particle.getDataType() != Void.class) return;
        for (int i = 0; i < points; i++) {
            double a = Math.PI * 2 * i / points;
            w.spawnParticle(particle, center.clone().add(Math.cos(a) * radius, 0.2, Math.sin(a) * radius) /* 0.2: 바닥에 묻히지 않게 살짝 띄움 */, 1, 0, 0, 0, 0);
        }
    }
}
