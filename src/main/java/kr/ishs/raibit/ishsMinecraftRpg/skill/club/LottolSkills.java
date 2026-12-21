package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * LOTTOL (생명과학) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/lottol.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 lottol.yml (그리고 자기 테스트)만 고친다.
 *
 * <pre>
 * lottol_photosynthesis  광합성 (기본기): 나를 회복 + 재생 효과
 * lottol_vampirism       흡혈 (특수기): 주변 적의 생명력을 빨아 피해 + 회복 + 거점 피해, 그 뒤 일정 시간 동안 준 피해의 일부만큼 회복
 * lottol_mitosis         세포 분열 (궁극기): 나와 주변 같은 동아리원 회복 + 재생 효과, 주변 적에게 독/나약함
 * lottol_regeneration    재생 (패시브): 일정 시간 피해를 받지 않으면 몇 초마다 최대 HP 의 일부 회복
 * </pre>
 */
public final class LottolSkills {

    private LottolSkills() {}

    /** 흡혈 중인 플레이어 → 상태 */
    private static final Map<UUID, Vampirism> VAMPIRES = new ConcurrentHashMap<>();
    /** 플레이어 → 마지막으로 피해를 받은 때 / 재생 패시브 카운터 */
    private static final Map<UUID, RegenClock> CLOCKS = new ConcurrentHashMap<>();

    /** 서버 시작 때 한 번 호출된다. type 이름은 "lottol_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active("lottol_photosynthesis", LottolSkills::photosynthesis);
        registry.active("lottol_vampirism", LottolSkills::vampirism);
        registry.active("lottol_mitosis", LottolSkills::mitosis);
        registry.passive("lottol_regeneration", new PassiveSkillHandler() {
            @Override
            public void onTick(PassiveContext ctx) {
                regenerationTick(ctx);
            }
        });
        registry.listener(new LottolListener());
        registry.cleanup(p -> {
            VAMPIRES.remove(p.getUniqueId());
            CLOCKS.remove(p.getUniqueId());
        }, () -> {
            VAMPIRES.clear();
            CLOCKS.clear();
        });
    }

    // ===== 광합성 =====

    private static boolean photosynthesis(SkillContext ctx) {
        SkillParams p = ctx.params();
        double healed = SkillEffects.healWithRegen(ctx, ctx.caster(), ctx.scaled("heal"),
                p.getTicks("regen-seconds", 5), p.getInt("regen-level", 2));
        SkillEffects.particle(ctx.caster().getLocation().add(0, 1, 0),
                p.getConstant(Particle.class, "particle", "HAPPY_VILLAGER"), p.getInt("particle-count", 20), 0.6);
        SkillEffects.sound(ctx.caster().getLocation(), p.getConstant(Sound.class, "sound", "BLOCK_AZALEA_LEAVES_PLACE"),
                (float) p.getDouble("sound-volume", 1.0));
        ctx.send("photosynthesis-healed", "amount", (int) Math.round(healed));
        return true;
    }

    // ===== 흡혈 =====

    private record Vampirism(long endsAtMillis, double ratio, SkillContext ctx) {}

    private static boolean vampirism(SkillContext ctx) {
        SkillParams p = ctx.params();
        int ticks = p.getTicks("duration-seconds", 6);
        double ratio = p.getDouble("lifesteal-ratio", 0.3);
        UUID id = ctx.caster().getUniqueId();
        Player caster = ctx.caster();

        // 시작할 때 주변 적에게서 생명력을 빨아온다 (피해 + hit-effects, 준 피해의 drain-heal-ratio 만큼 회복)
        double damage = ctx.scaled("damage");
        double drained = 0;
        Particle drainParticle = p.getConstant(Particle.class, "drain-particle", "DAMAGE_INDICATOR");
        for (Player t : ctx.hostilesInRadius(p.getDouble("drain-radius", 5))) {
            double before = ctx.dealtTo(t);
            if (!ctx.damage(t, damage)) continue;
            drained += ctx.dealtTo(t) - before;
            SkillEffects.particle(t.getLocation().add(0, 1, 0), drainParticle, 6, 0.3);
        }
        double back = ctx.heal(caster, lifesteal(drained, p.getDouble("drain-heal-ratio", 0.5)));
        int bases = ctx.damageBases(caster.getLocation());
        if (drained > 0 || bases > 0) ctx.send("vampirism-drain", "amount", (int) Math.round(back));

        Vampirism state = new Vampirism(System.currentTimeMillis() + ticks * 50L, ratio, ctx);
        VAMPIRES.put(id, state);
        SkillEffects.sound(ctx.caster().getLocation(), p.getConstant(Sound.class, "sound", "ENTITY_BAT_TAKEOFF"),
                (float) p.getDouble("sound-volume", 1.0));
        ctx.send("vampirism-start", "seconds", SkillService.format(ticks / 20.0),
                "percent", SkillService.format(Math.round(ratio * 1000) / 10.0));
        ctx.runLater(ticks, () -> {
            // 그 사이 다시 써서 새 상태가 생겼으면 그대로 둔다
            if (VAMPIRES.remove(id, state) && ctx.caster().isOnline()) ctx.send("vampirism-end");
        });
        return true;
    }

    /** 흡혈 회복량: 준 피해 x 비율 (음수는 0) */
    static double lifesteal(double damage, double ratio) {
        if (damage <= 0 || ratio <= 0) return 0;
        return damage * ratio;
    }

    // ===== 세포 분열 =====

    private static boolean mitosis(SkillContext ctx) {
        SkillParams p = ctx.params();
        double amount = ctx.scaled("heal");
        int regenTicks = p.getTicks("regen-seconds", 8);
        int regenLevel = p.getInt("regen-level", 2);
        Particle particle = p.getConstant(Particle.class, "particle", "HEART");
        int particleCount = p.getInt("particle-count", 8);
        List<Player> allies = new ArrayList<>(ctx.alliesInRadius(p.getDouble("radius", 10), true));
        if (!allies.contains(ctx.caster())) allies.add(0, ctx.caster());
        Player caster = ctx.caster();
        for (Player t : allies) {
            double healed = SkillEffects.healWithRegen(ctx, t, amount, regenTicks, regenLevel);
            SkillEffects.particle(t.getLocation().add(0, 1, 0), particle, particleCount, 0.5);
            if (!t.equals(caster)) ctx.send(t, "mitosis-received", "caster", caster.getName(), "amount", (int) Math.round(healed));
        }
        // 분열한 세포가 주변 적을 감싼다: enemy-effects (직접 피해는 없음)
        int enemyTicks = Math.max(1, p.getTicks("enemy-effect-seconds", 5));
        List<PotionEffect> debuffs = new ArrayList<>();
        SkillParams list = p.sub("enemy-effects");
        for (String key : list.keys()) {
            PotionEffectType type = list.sub(key).getConstant(PotionEffectType.class, "type", "POISON");
            if (type != null) debuffs.add(new PotionEffect(type, enemyTicks, Math.max(1, list.sub(key).getInt("level", 1)) - 1));
        }
        for (Player t : ctx.hostilesInRadius(p.getDouble("radius", 10))) {
            for (PotionEffect pe : debuffs) t.addPotionEffect(pe);
            ctx.send(t, "mitosis-victim", "caster", caster.getName());
        }
        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "sound", "BLOCK_SLIME_BLOCK_BREAK"),
                (float) p.getDouble("sound-volume", 1.0));
        ctx.send("mitosis-cast", "count", allies.size() - 1, "amount", (int) Math.round(amount));
        return true;
    }

    // ===== 재생 (패시브) =====

    /** 마지막 피해 시각과 재생 카운터. 서버 없이 테스트할 수 있게 계산만 한다 */
    static final class RegenClock {
        long lastDamagedMillis = Long.MIN_VALUE / 2;
        int counter = Integer.MAX_VALUE / 2; // 처음에는 바로 회복할 수 있게

        /**
         * 1초마다 부른다. idleMillis 동안 피해가 없었으면 intervalSeconds 번째 호출마다 true (회복할 때).
         * 피해를 받으면 다시 idleMillis 를 기다리고, 그 뒤 첫 호출에 바로 회복한다.
         */
        boolean tick(long nowMillis, long idleMillis, int intervalSeconds) {
            int interval = Math.max(1, intervalSeconds);
            if (nowMillis - lastDamagedMillis < idleMillis) {
                counter = interval - 1;
                return false;
            }
            if (++counter >= interval) {
                counter = 0;
                return true;
            }
            return false;
        }
    }

    private static void regenerationTick(PassiveContext ctx) {
        Player p = ctx.player();
        if (p.isDead() || ctx.data().getCurrentHp() >= ctx.data().getMaxHp()) return;
        SkillParams params = ctx.params();
        long idle = Math.round(params.getDouble("idle-seconds", 5) * 1000);
        int interval = params.getInt("interval-seconds", 3);
        RegenClock clock = CLOCKS.computeIfAbsent(p.getUniqueId(), k -> new RegenClock());
        if (!clock.tick(System.currentTimeMillis(), idle, interval)) return;
        double amount = ctx.data().getMaxHp() * params.getDouble("heal-percent", 1) / 100.0;
        if (ctx.heal(p, amount) > 0) {
            SkillEffects.particle(p.getLocation().add(0, 1, 0),
                    params.getConstant(Particle.class, "particle", "HAPPY_VILLAGER"), params.getInt("particle-count", 3), 0.4);
        }
    }

    // ===== 이벤트 =====

    /** 흡혈 회복, 재생 패시브의 "마지막 피해 시각" 기록 */
    public static final class LottolListener implements Listener {

        /**
         * 커스텀 HP 처리(StatListener, HIGH)보다 먼저, 그리고 PvP 규칙/패시브 피해 훅(NORMAL, 먼저 등록됨) 다음에 본다.
         * 이미 취소된 피해(무적, 같은 동아리 등)는 세지 않는다.
         */
        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onDamage(EntityDamageEvent event) {
            if (!(event.getEntity() instanceof Player victim)) return;
            CLOCKS.computeIfAbsent(victim.getUniqueId(), k -> new RegenClock()).lastDamagedMillis = System.currentTimeMillis();

            if (!(event instanceof EntityDamageByEntityEvent byEntity)) return;
            Player attacker = attackerOf(byEntity.getDamager());
            if (attacker == null || attacker.equals(victim)) return;
            Vampirism v = VAMPIRES.get(attacker.getUniqueId());
            if (v == null) return;
            if (System.currentTimeMillis() > v.endsAtMillis()) {
                VAMPIRES.remove(attacker.getUniqueId(), v);
                return;
            }
            // 남은 HP 보다 큰 피해(오버킬)는 실제로 깎인 만큼만 센다 (StatListener 가 이 다음에 커스텀 HP 를 깎는다)
            PlayerData vd = PlayerManager.getInstance().getPlayerData(victim.getUniqueId());
            double landed = vd == null ? 0 : Math.min(event.getFinalDamage(), Math.max(0, vd.getCurrentHp()));
            double amount = lifesteal(landed, v.ratio());
            if (amount <= 0 || attacker.isDead()) return;
            double healed = v.ctx().heal(attacker, amount);
            if (healed > 0) v.ctx().actionBar(attacker, "vampirism-heal", "amount", SkillService.format(Math.round(healed * 10) / 10.0));
        }

        private static Player attackerOf(Entity damager) {
            if (damager instanceof Player p) return p;
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
            return null;
        }
    }
}
