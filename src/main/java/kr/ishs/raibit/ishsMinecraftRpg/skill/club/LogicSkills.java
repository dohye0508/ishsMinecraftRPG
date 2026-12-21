package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;

/**
 * LOGIC (수학) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/logic.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 logic.yml (그리고 자기 테스트)만 고친다.
 *
 * <ul>
 *   <li>logic_roulette (기본기): 다음 근접/화살 한 방(플레이어 대상)에 가중치 랜덤 배율. 늘어나는 피해는 damage-cap 까지</li>
 *   <li>logic_formation_break (특수기): 주변 적에게 피해 + 약화 효과(hit-effects) + 거점 피해</li>
 *   <li>logic_reductio (궁극기): 일정 시간 플레이어 피해 무효 + 반사 (반사 피해는 공격자마다 damage-cap 까지)</li>
 *   <li>logic_probability (패시브): 지능 비례 치명타</li>
 * </ul>
 */
public final class LogicSkills {

    private LogicSkills() {}

    public static final String ROULETTE = "logic_roulette";
    public static final String FORMATION_BREAK = "logic_formation_break";
    public static final String REDUCTIO = "logic_reductio";
    public static final String PROBABILITY = "logic_probability";

    /** 룰렛 결과 하나 (yml params.outcomes.&lt;이름&gt;) */
    public record Outcome(String id, double multiplier, double weight, String label) {}

    /** 뽑아 둔 룰렛 결과: 시전 정보(문구 보내기용), 결과, 끝나는 시각(ms) */
    private record PendingRoulette(SkillContext ctx, Outcome outcome, long expiresAt) {}

    /** 귀류법 유지 상태: 시전 정보, 반사 비율, 끝나는 시각(ms) */
    private record ActiveReductio(SkillContext ctx, double ratio, long expiresAt) {}

    /** 시전자 UUID → 아직 쓰지 않은 룰렛 결과 */
    private static final Map<UUID, PendingRoulette> ROULETTE_PENDING = new ConcurrentHashMap<>();
    /** 시전자 UUID → 귀류법 유지 상태 */
    private static final Map<UUID, ActiveReductio> REDUCTIO_ACTIVE = new ConcurrentHashMap<>();
    /** 귀류법 반사 피해를 주는 중인지 (서로 귀류법이면 무한히 주고받지 않게) */
    private static boolean reflecting;

    /** 서버 시작 때 한 번 호출된다. type 이름은 "logic_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active(ROULETTE, LogicSkills::roulette);
        registry.active(FORMATION_BREAK, LogicSkills::formationBreak);
        registry.active(REDUCTIO, LogicSkills::reductio);
        registry.passive(PROBABILITY, new ProbabilityPassive());
        registry.listener(new LogicListener());
        registry.cleanup(p -> {
            ROULETTE_PENDING.remove(p.getUniqueId());
            REDUCTIO_ACTIVE.remove(p.getUniqueId());
        }, () -> {
            ROULETTE_PENDING.clear();
            REDUCTIO_ACTIVE.clear();
        });
    }

    // ===== 순수 계산 (테스트용) =====

    /** params.outcomes 아래 항목들을 결과 목록으로 읽는다 (파일 순서) */
    public static List<Outcome> readOutcomes(SkillParams params) {
        SkillParams outcomes = params.sub("outcomes");
        List<Outcome> out = new ArrayList<>();
        for (String id : outcomes.keys()) {
            SkillParams o = outcomes.sub(id);
            double m = o.getDouble("multiplier", 1);
            out.add(new Outcome(id, m, o.getDouble("weight", 0), o.getString("label", "x" + SkillService.format(m))));
        }
        return out;
    }

    /**
     * 룰렛 배율을 적용한 피해. 배율로 늘어나는 양은 bonusCap 까지 (0 이하면 제한 없음). 줄어드는 배율(x0)은 그대로.
     */
    public static double boosted(double damage, double multiplier, double bonusCap) {
        double out = damage * Math.max(0, multiplier);
        if (bonusCap > 0) out = Math.min(out, damage + bonusCap);
        return out;
    }

    /**
     * 가중치 랜덤 뽑기. roll 은 [0, 1) 의 난수. 비중이 0 이하인 결과는 뽑히지 않는다.
     * 뽑을 결과가 없으면 null.
     */
    public static Outcome pick(List<Outcome> outcomes, double roll) {
        double total = 0;
        for (Outcome o : outcomes) if (o.weight() > 0) total += o.weight();
        if (total <= 0) return null;
        double target = Math.max(0, Math.min(roll, 1 - 1e-12)) * total;
        Outcome last = null;
        for (Outcome o : outcomes) {
            if (o.weight() <= 0) continue;
            last = o;
            target -= o.weight();
            if (target < 0) return o;
        }
        return last;
    }

    /** 치명타 확률 (0~1). 지능 x 지능당 %, 최대 max % */
    public static double critChance(int intel, double chancePerIntelPercent, double maxChancePercent) {
        double percent = Math.min(maxChancePercent, Math.max(0, intel) * chancePerIntelPercent);
        return Math.max(0, Math.min(1, percent / 100.0));
    }

    // ===== LOGINO 룰렛 =====

    private static boolean roulette(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        Outcome outcome = pick(readOutcomes(p), ThreadLocalRandom.current().nextDouble());
        if (outcome == null) outcome = new Outcome("none", 1, 1, "x1");
        int windowTicks = Math.max(1, p.getTicks("window-seconds", 10));
        PendingRoulette pending = new PendingRoulette(ctx, outcome, System.currentTimeMillis() + windowTicks * 50L);
        ROULETTE_PENDING.put(caster.getUniqueId(), pending);

        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "sound", "BLOCK_NOTE_BLOCK_CHIME"),
                (float) p.getDouble("sound-volume", 1.0));
        ctx.send("roulette-result", "result", Messages.color(outcome.label()),
                "seconds", SkillService.format(windowTicks / 20.0));

        ctx.runLater(windowTicks, () -> {
            // 그새 다시 돌렸거나 이미 썼으면 아무것도 하지 않는다
            if (ROULETTE_PENDING.remove(caster.getUniqueId(), pending) && caster.isOnline()) {
                ctx.send("roulette-expired");
            }
        });
        return true;
    }

    // ===== 진형 파괴 =====

    private static boolean formationBreak(SkillContext ctx) {
        SkillParams p = ctx.params();
        double radius = p.getDouble("radius", 6);
        List<Player> targets = ctx.hostilesInRadius(radius);
        // 적 거점 근처라면 사람이 없어도 거점을 때린다
        int bases = ctx.damageBases(ctx.caster().getLocation());
        if (targets.isEmpty() && bases == 0) {
            ctx.send("formation-no-target", "radius", SkillService.format(radius));
            return false; // 마나/쿨타임 소모 안 함
        }
        double damage = ctx.scaled("damage");
        Particle particle = p.getConstant(Particle.class, "particle", "CRIT");
        int particleCount = p.getInt("particle-count", 20);
        SkillEffects.sound(ctx.caster().getLocation(), p.getConstant(Sound.class, "sound", "ENTITY_IRON_GOLEM_HURT"),
                (float) p.getDouble("sound-volume", 1.0));

        SkillEffects.particle(ctx.caster().getLocation().add(0, 0.2, 0),
                p.getConstant(Particle.class, "ring-particle", "SWEEP_ATTACK"), p.getInt("ring-particle-count", 12), radius / 2);
        int count = 0;
        for (Player t : targets) {
            if (!ctx.damage(t, damage)) continue; // 피해와 함께 hit-effects(구속, 나약함 등)가 걸린다
            count++;
            SkillEffects.particle(t.getLocation().add(0, 2.1, 0), particle, particleCount, 0.4);
            ctx.send(t, "formation-victim", "caster", ctx.caster().getName());
        }
        ctx.send("formation-cast", "count", count);
        return true;
    }

    // ===== 귀류법 =====

    private static boolean reductio(SkillContext ctx) {
        SkillParams p = ctx.params();
        Player caster = ctx.caster();
        int ticks = Math.max(1, p.getTicks("seconds", 8));
        double ratio = Math.max(0, p.getDouble("reflect-ratio", 1.0));
        ActiveReductio state = new ActiveReductio(ctx, ratio, System.currentTimeMillis() + ticks * 50L);
        REDUCTIO_ACTIVE.put(caster.getUniqueId(), state);

        SkillEffects.sound(caster.getLocation(), p.getConstant(Sound.class, "sound", "BLOCK_ENCHANTMENT_TABLE_USE"),
                (float) p.getDouble("sound-volume", 1.0));
        ctx.send("reductio-start", "seconds", SkillService.format(ticks / 20.0));

        Particle particle = p.getConstant(Particle.class, "particle", "ENCHANT");
        int particleCount = p.getInt("particle-count", 15);
        ctx.runTimer(0L, 10L, task -> {
            if (REDUCTIO_ACTIVE.get(caster.getUniqueId()) != state || !caster.isOnline()) {
                task.cancel();
                return;
            }
            SkillEffects.particle(caster.getLocation().add(0, 1, 0), particle, particleCount, 0.6);
        });
        ctx.runLater(ticks, () -> {
            if (REDUCTIO_ACTIVE.remove(caster.getUniqueId(), state) && caster.isOnline()) ctx.send("reductio-end");
        });
        return true;
    }

    private static ActiveReductio activeReductio(Player p) {
        ActiveReductio r = REDUCTIO_ACTIVE.get(p.getUniqueId());
        if (r == null) return null;
        if (System.currentTimeMillis() > r.expiresAt()) {
            REDUCTIO_ACTIVE.remove(p.getUniqueId(), r);
            return null;
        }
        return r;
    }

    // ===== 피해 처리 (귀류법, 룰렛) =====

    /**
     * 플레이어 간 피해. SkillListener 의 패시브 훅(같은 NORMAL, 먼저 등록됨) 다음, StatListener(HIGH) 가 커스텀 HP 를
     * 깎기 전에 불린다. 같은 동아리 등으로 이미 취소된 피해는 건너뛴다.
     */
    public static final class LogicListener implements Listener {

        @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
        public void onPlayerDamage(EntityDamageByEntityEvent event) {
            if (!(event.getEntity() instanceof Player victim)) return;
            Player attacker = attackerOf(event.getDamager());
            if (attacker == null || attacker.equals(victim)) return;
            SkillService service = SkillService.get();
            if (service == null) return;

            // 귀류법: 피해 무효 + 공격자에게 되돌려 주기
            ActiveReductio reductio = activeReductio(victim);
            if (reductio != null) {
                double damage = event.getDamage();
                event.setCancelled(true);
                if (reflecting) return; // 반사된 피해를 다시 반사하지 않는다
                // 한 공격자에게 되돌려 주는 피해 합계는 귀류법 한 번에 damage-cap 까지
                double back = Math.min(damage * reductio.ratio(), reductio.ctx().remainingCap(attacker));
                boolean dealt = false;
                reflecting = true;
                try {
                    if (back > 0) dealt = reductio.ctx().damage(attacker, back);
                } finally {
                    reflecting = false;
                }
                if (dealt) {
                    reductio.ctx().send(victim, "reductio-reflect", "target", attacker.getName(),
                            "damage", SkillService.format(back));
                    reductio.ctx().send(attacker, "reductio-reflected", "caster", victim.getName());
                }
                return;
            }

            // LOGINO 룰렛: 공격자의 다음 근접/화살 한 방에 배율 (스킬 피해에는 쓰지 않는다)
            if (reflecting || service.isSkillDamage(victim)) return;
            PendingRoulette pending = ROULETTE_PENDING.get(attacker.getUniqueId());
            if (pending == null) return;
            if (System.currentTimeMillis() > pending.expiresAt()) {
                ROULETTE_PENDING.remove(attacker.getUniqueId(), pending);
                return;
            }
            if (!service.targets().isHostileTarget(attacker, victim)) return; // 면역/안전 구역 대상에게는 쓰지 않고 남긴다
            if (!ROULETTE_PENDING.remove(attacker.getUniqueId(), pending)) return;
            double damage = boosted(event.getDamage(), pending.outcome().multiplier(), pending.ctx().skill().damageCap);
            event.setDamage(damage);
            if (pending.outcome().multiplier() > 1) service.applyHitEffects(victim, pending.ctx().skill());
            pending.ctx().send(attacker, "roulette-hit", "target", victim.getName(),
                    "result", Messages.color(pending.outcome().label()), "damage", SkillService.format(damage));
        }

        private static Player attackerOf(Entity damager) {
            if (damager instanceof Player p) return p;
            if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) return p;
            return null;
        }
    }

    // ===== 확률론 (패시브) =====

    private static final class ProbabilityPassive implements PassiveSkillHandler {
        @Override
        public double onDamageDealt(PassiveContext ctx, Player victim, double damage, EntityDamageByEntityEvent event) {
            SkillParams p = ctx.params();
            double chance = critChance(ctx.data().getIntel(), p.getDouble("chance-per-intel", 0.5),
                    p.getDouble("max-chance", 30));
            if (chance <= 0 || ThreadLocalRandom.current().nextDouble() >= chance) return damage;
            Location at = victim.getLocation().add(0, 1, 0);
            SkillEffects.particle(at, p.getConstant(Particle.class, "particle", "CRIT"), p.getInt("particle-count", 15), 0.4);
            ctx.actionBar(ctx.player(), "crit");
            return damage * p.getDouble("damage-multiplier", 1.5);
        }
    }
}
