package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.Status;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * WIN (물리) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/win.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 win.yml (그리고 자기 테스트)만 고친다.
 *
 * <ul>
 *   <li>충격파 (기본기): 공용 type earthquake (yml 만으로 설정)</li>
 *   <li>win_cansat (특수기): 위로 발사 → 착지 때 범위 내려찍기 + 거점 피해 (이번 점프 낙하 피해 없음)</li>
 *   <li>win_momentum (궁극기): 보는 방향으로 돌진, 길 근처 적에게 피해 + 강한 넉백</li>
 *   <li>win_inertia (패시브): 가만히 있거나 한 방향으로 곧게 움직이는 동안 받는 플레이어 피해 감소.
 *       (PvP 넉백은 서버에서 꺼져 있어 넉백 감소는 의미가 없어 바꿨다)</li>
 * </ul>
 */
public final class WinSkills {

    private WinSkills() {}

    public static final String CANSAT = "win_cansat";
    public static final String MOMENTUM = "win_momentum";
    public static final String INERTIA = "win_inertia";

    /** 관성: 이 각도(도)보다 크게 방향을 틀면 "곧게 움직이지 않는" 것으로 본다 (yml 기본값과 같게) */
    private static final double TURN_DEGREES = 25;

    /** 플레이어 몸 중심 높이 (발 기준, 블록) */
    private static final double BODY_CENTER = 0.9;
    /** 플레이어 몸 반폭 (벽과의 간격, 블록) */
    private static final double BODY_HALF_WIDTH = 0.35;

    /** 캔위성 낙하 보호: 플레이어 UUID → 이번 발사 표시 (다시 발사하면 바뀌어, 이전 발사의 해제 예약이 새 보호를 풀지 않음) */
    private static final Map<UUID, Object> FALL_PROTECT = new ConcurrentHashMap<>();

    /** 플레이어 → 움직임 기록 (관성 패시브가 "곧게 움직이는 중"인지 본다) */
    private static final Map<UUID, Heading> HEADINGS = new ConcurrentHashMap<>();

    /** 관성: 가만히 있거나 직선으로 움직이는 동안 받는 피해 x damage-multiplier */
    private static final PassiveSkillHandler INERTIA_HANDLER = new PassiveSkillHandler() {
        @Override
        public double onDamageTaken(PassiveContext ctx, Player attacker, double damage, EntityDamageByEntityEvent e) {
            SkillParams p = ctx.params();
            Heading h = HEADINGS.get(ctx.player().getUniqueId());
            long last = h == null ? Long.MIN_VALUE / 2 : h.lastTurnMillis;
            if (!steady(last, System.currentTimeMillis(), Math.round(p.getDouble("steady-seconds", 1.0) * 1000))) return damage;
            return damage * Math.max(0, p.getDouble("damage-multiplier", 0.8));
        }
    };

    /** 마지막 수평 이동 방향과, 마지막으로 방향을 튼 시각 */
    static final class Heading {
        double dx, dz;
        boolean known;
        long lastTurnMillis = Long.MIN_VALUE / 2;
    }

    /** 서버 시작 때 한 번 호출된다. type 이름은 "win_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active(CANSAT, WinSkills::cansat);
        registry.active(MOMENTUM, WinSkills::momentum);
        registry.passive(INERTIA, INERTIA_HANDLER);
        registry.listener(new WinListener());
        registry.cleanup(p -> {
            FALL_PROTECT.remove(p.getUniqueId());
            HEADINGS.remove(p.getUniqueId());
        }, () -> {
            FALL_PROTECT.clear();
            HEADINGS.clear();
        });
    }

    // ===== 순수 계산 (테스트용) =====

    /** 점 p 와 선분 a-b 사이의 거리 */
    public static double distanceToSegment(Vector p, Vector a, Vector b) {
        Vector ab = b.clone().subtract(a);
        double len2 = ab.lengthSquared();
        if (len2 < 1e-12) return p.distance(a);
        double t = Math.max(0, Math.min(1, p.clone().subtract(a).dot(ab) / len2));
        return p.distance(a.clone().add(ab.multiply(t)));
    }

    /**
     * 돌진 방향. horizontalOnly 면 수평 성분만 쓰고, 똑바로 위/아래를 보고 있으면 yaw(도) 방향을 쓴다. 단위 벡터.
     */
    public static Vector dashDirection(Vector look, float yawDegrees, boolean horizontalOnly) {
        Vector d = look.clone();
        if (horizontalOnly) d.setY(0);
        if (d.lengthSquared() < 1e-6) {
            double yaw = Math.toRadians(yawDegrees);
            d = new Vector(-Math.sin(yaw), 0, Math.cos(yaw));
        }
        return d.normalize();
    }

    /** from 에서 to 쪽 바깥으로 밀어내는 속도. 겹쳐 있으면 fallback 방향 */
    public static Vector knockAway(Vector from, Vector to, Vector fallback, double horizontal, double vertical) {
        Vector d = to.clone().subtract(from).setY(0);
        if (d.lengthSquared() < 1e-6) d = fallback.clone().setY(0);
        if (d.lengthSquared() < 1e-6) return new Vector(0, vertical, 0);
        return d.normalize().multiply(horizontal).setY(vertical);
    }

    /** 이 거리(블록)보다 짧은 한 번의 움직임은 "제자리"로 본다 (고개만 돌리기, 미세한 흔들림) */
    static final double STILL_STEP = 0.03;

    /**
     * 수평 이동 방향이 (px, pz) 에서 (nx, nz) 로 바뀔 때 thresholdDegrees 보다 크게 틀었는지.
     * 어느 쪽이든 제자리 이동이면 튼 것이 아니다.
     */
    public static boolean turned(double px, double pz, double nx, double nz, double thresholdDegrees) {
        double a = Math.hypot(px, pz), b = Math.hypot(nx, nz);
        if (a < STILL_STEP || b < STILL_STEP) return false;
        double cos = (px * nx + pz * nz) / (a * b);
        return cos < Math.cos(Math.toRadians(thresholdDegrees));
    }

    /** 마지막으로 방향을 튼 뒤 steadyMillis 이상 지났는지 (가만히 있어도 방향을 틀지 않은 것) */
    public static boolean steady(long lastTurnMillis, long nowMillis, long steadyMillis) {
        return nowMillis - lastTurnMillis >= steadyMillis;
    }

    /** 움직임 하나를 기록한다. 방향을 thresholdDegrees 보다 크게 틀면 그 시각을 남긴다 */
    static void track(Heading h, double dx, double dz, double thresholdDegrees, long now) {
        if (Math.hypot(dx, dz) < STILL_STEP) return; // 제자리: 직선 유지로 본다
        if (h.known && turned(h.dx, h.dz, dx, dz, thresholdDegrees)) h.lastTurnMillis = now;
        h.dx = dx;
        h.dz = dz;
        h.known = true;
    }

    // ===== 캔위성 발사 =====

    private static boolean cansat(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        UUID id = caster.getUniqueId();
        Object token = new Object();
        FALL_PROTECT.put(id, token);

        Vector v = caster.getVelocity();
        caster.setVelocity(new Vector(v.getX(), p.getDouble("launch-velocity", 1.6), v.getZ()));
        caster.setFallDistance(0f);
        float volume = (float) p.getDouble("sound-volume", 1.0);
        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "launch-sound", "ENTITY_FIREWORK_ROCKET_LAUNCH"), volume);
        ctx.send("cansat-launch");

        int minAir = Math.max(1, p.getTicks("min-air-seconds", 0.3));
        int maxAir = Math.max(minAir + 1, p.getTicks("max-air-seconds", 10));
        int grace = Math.max(1, p.getTicks("landing-grace-seconds", 1));
        Particle trail = p.getConstant(Particle.class, "trail-particle", "FIREWORK");
        int trailCount = p.getInt("trail-particle-count", 2);
        int[] age = {0};
        ctx.runTimer(1L, 1L, task -> {
            age[0]++;
            if (!caster.isOnline() || caster.isDead()) {
                task.cancel();
                FALL_PROTECT.remove(id, token);
                return;
            }
            SkillEffects.particle(caster.getLocation(), trail, trailCount, 0.1);
            if (age[0] >= minAir && landed(caster)) {
                task.cancel();
                slam(ctx);
                ctx.runLater(grace, () -> FALL_PROTECT.remove(id, token));
            } else if (age[0] >= maxAir) {
                task.cancel();
                FALL_PROTECT.remove(id, token);
            }
        });
        return true;
    }

    @SuppressWarnings("deprecation") // isOnGround: 프레임워크(ControlSession)와 같은 방식
    private static boolean landed(Player p) {
        return p.isOnGround() || p.isInWater() || p.isInLava() || p.isClimbing();
    }

    private static void slam(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        Location center = caster.getLocation();
        double damage = ctx.scaled("damage");
        double horizontal = p.getDouble("knockback-horizontal", 1.2);
        double vertical = p.getDouble("knockback-vertical", 0.5);
        SkillEffects.sound(center, p.getConstant(Sound.class, "slam-sound", "ENTITY_GENERIC_EXPLODE"),
                (float) p.getDouble("sound-volume", 1.0));
        SkillEffects.particle(center, p.getConstant(Particle.class, "slam-particle", "EXPLOSION"),
                p.getInt("slam-particle-count", 3), 1.0);

        int count = 0;
        for (Player t : ctx.hostilesInRadius(p.getDouble("slam-radius", 4))) {
            if (!ctx.damage(t, damage)) continue;
            count++;
            pushVictim(ctx, t, knockAway(center.toVector(), t.getLocation().toVector(), ctx.direction(), horizontal, vertical));
            ctx.send(t, "cansat-victim", "caster", caster.getName());
        }
        ctx.send("cansat-slam", "count", count);
        ctx.damageBases(center);
    }

    // ===== 운동량 보존 =====

    private static boolean momentum(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        Vector dir = dashDirection(ctx.direction(), caster.getLocation().getYaw(), p.getBoolean("horizontal-only", true));
        int ticks = Math.max(1, p.getTicks("dash-seconds", 0.5));
        double step = Math.max(0, p.getDouble("distance", 10)) / ticks;
        double hitRadius = p.getDouble("hit-radius", 1.5);
        double damage = ctx.scaled("damage");
        double horizontal = p.getDouble("knockback-horizontal", 2.0);
        double vertical = p.getDouble("knockback-vertical", 0.6);
        double exitSpeed = p.getDouble("exit-speed", 0.3);
        float volume = (float) p.getDouble("sound-volume", 1.0);
        Sound hitSound = p.getConstant(Sound.class, "hit-sound", "ENTITY_PLAYER_ATTACK_KNOCKBACK");
        Particle trail = p.getConstant(Particle.class, "trail-particle", "CLOUD");
        int trailCount = p.getInt("trail-particle-count", 3);
        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "sound", "ENTITY_PLAYER_ATTACK_SWEEP"), volume);

        Set<UUID> hit = new HashSet<>();
        boolean[] stopped = {false};
        ctx.repeat(0L, 1L, ticks, i -> {
            if (stopped[0]) return;
            if (!caster.isOnline() || caster.isDead() || ctx.status().has(caster, Status.FREEZE)) {
                stopped[0] = true;
                return;
            }
            Location from = caster.getLocation();
            double allowed = clearDistance(from, dir, step);
            boolean last = i == ticks - 1;
            if (allowed > 1e-3) {
                Location to = from.clone().add(dir.clone().multiply(allowed));
                caster.teleport(to);
                caster.setFallDistance(0f);
                SkillEffects.particle(from.clone().add(0, BODY_CENTER, 0), trail, trailCount, 0.2);

                Vector a = from.toVector().add(new Vector(0, BODY_CENTER, 0));
                Vector b = to.toVector().add(new Vector(0, BODY_CENTER, 0));
                Location mid = from.clone().add(dir.clone().multiply(allowed / 2));
                List<Player> near = ctx.targets().hostilesInRadius(caster, mid, allowed / 2 + hitRadius + 1);
                for (Player t : near) {
                    if (hit.contains(t.getUniqueId())) continue;
                    Vector body = t.getLocation().toVector().add(new Vector(0, BODY_CENTER, 0));
                    if (distanceToSegment(body, a, b) > hitRadius) continue;
                    if (!ctx.damage(t, damage)) continue;
                    hit.add(t.getUniqueId());
                    pushVictim(ctx, t, knockAway(from.toVector(), t.getLocation().toVector(), dir, horizontal, vertical));
                    SkillEffects.sound(t.getLocation(), hitSound, volume);
                    ctx.send(t, "momentum-victim", "caster", caster.getName());
                }
            }
            if (allowed < step - 1e-6) stopped[0] = true; // 벽에 막힘
            if (stopped[0] || last) {
                caster.setVelocity(dir.clone().multiply(exitSpeed));
                if (!hit.isEmpty()) ctx.send("momentum-hit", "count", hit.size());
                stopped[0] = true;
            } else {
                caster.setVelocity(new Vector(0, 0, 0));
            }
        });
        return true;
    }

    /**
     * from(발 위치)에서 dir 로 step 만큼 갈 때 벽에 막히지 않고 갈 수 있는 거리.
     * 발 근처와 머리 높이에서 블록 레이캐스트를 하고, 몸 반폭만큼 간격을 둔다.
     */
    private static double clearDistance(Location from, Vector dir, double step) {
        if (from.getWorld() == null || step <= 0) return 0;
        double allowed = step;
        for (double h : new double[]{0.1, BODY_CENTER, 1.7}) {
            Location start = from.clone().add(0, h, 0);
            RayTraceResult r = from.getWorld().rayTraceBlocks(start, dir, step + BODY_HALF_WIDTH,
                    FluidCollisionMode.NEVER, true);
            if (r == null) continue;
            double d = r.getHitPosition().distance(start.toVector()) - BODY_HALF_WIDTH;
            allowed = Math.min(allowed, Math.max(0, d));
        }
        return allowed;
    }

    /** 맞은 적을 밀어낸다 (지형 안전 규칙은 StatusService.push 가 적용) */
    private static void pushVictim(ClubContext ctx, Player victim, Vector velocity) {
        ctx.status().push(victim, velocity);
    }

    // ===== 리스너: 캔위성 낙하 보호, 관성 움직임 기록 =====

    public static final class WinListener implements Listener {

        /** 캔위성 발사 중이면 낙하 피해를 막는다 (StatListener 가 커스텀 HP 를 깎기 전에) */
        @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
        public void onFall(EntityDamageEvent event) {
            if (event.getCause() != EntityDamageEvent.DamageCause.FALL) return;
            if (event.getEntity() instanceof Player p && FALL_PROTECT.containsKey(p.getUniqueId())) {
                event.setCancelled(true);
            }
        }

        /** 관성: 수평 이동 방향을 기록한다 (방향을 크게 틀면 잠시 피해 감소가 꺼진다) */
        @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
        public void onMove(PlayerMoveEvent event) {
            if (!event.hasChangedPosition()) return;
            Location from = event.getFrom(), to = event.getTo();
            if (from.getWorld() != to.getWorld()) return;
            double threshold = TURN_DEGREES;
            SkillService service = SkillService.get();
            if (service != null) {
                var kit = service.kitOf(event.getPlayer());
                var inertia = kit == null ? null : kit.passives.values().stream()
                        .filter(d -> INERTIA.equalsIgnoreCase(d.type)).findFirst().orElse(null);
                if (inertia == null) return; // 관성 패시브가 없는 사람은 기록하지 않는다
                threshold = inertia.params.getDouble("turn-degrees", TURN_DEGREES);
            }
            Heading h = HEADINGS.computeIfAbsent(event.getPlayer().getUniqueId(), k -> new Heading());
            track(h, to.getX() - from.getX(), to.getZ() - from.getZ(), threshold, System.currentTimeMillis());
        }
    }
}
