package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveSkillHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillContext;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillEffects;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTargets;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit.RaibitListener;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit.RaibitMath;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit.RaibitState;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.ControlHandler;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.ControlSession;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.StatusService;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * RAIBIT (정보) 동아리 스킬. 수치/이름/설명/문구는 configs/ishsMinecraftRpg/skills/raibit.yml 에 있다.
 * 사용법은 docs/SKILL_FRAMEWORK.md 참고. 이 동아리 담당자는 이 파일과 raibit.yml (그리고 자기 테스트)만 고친다.
 *
 * <p>RAIBIT 는 "관리자/해커" 컨셉으로 일부러 가장 강한 동아리다.
 * 조종 스킬(입력 해킹, 원격 조종, 백도어, 봇넷)은 모두 {@link StatusService#control} 을 거쳐 조종 안전 규칙을 따르고,
 * 이동 입력을 바꾸는 부분은 {@link RaibitListener} 가 지형 안전 규칙과 함께 처리한다.</p>
 */
public final class RaibitSkills {

    private RaibitSkills() {}

    /** clubs.yml 의 동아리 ID */
    public static final String CLUB = "RAIBIT";

    public static final String TP = "raibit_tp";
    public static final String KICK = "raibit_kick";
    public static final String FREEZE = "raibit_freeze";
    public static final String INPUT_HACK = "raibit_input_hack";
    public static final String SPECTATOR = "raibit_spectator";
    public static final String REMOTE_CONTROL = "raibit_remote_control";
    public static final String BACKDOOR = "raibit_backdoor";
    public static final String ADMIN_MODE = "raibit_admin_mode";
    public static final String BOTNET = "raibit_botnet";
    public static final String ADMIN_VIEW = "raibit_admin_view";
    public static final String OVERCLOCK = "raibit_overclock";

    /** type 마다 코드가 읽는 params 키 (테스트가 yml 에 모두 적혀 있는지 확인한다) */
    public static final Map<String, List<String>> PARAMS = new LinkedHashMap<>();

    static {
        PARAMS.put(TP, List.of("range", "behind-distance", "min-distance", "sound", "sound-volume"));
        PARAMS.put(KICK, List.of("range", "title-seconds", "sound", "sound-volume"));
        PARAMS.put(FREEZE, List.of("range", "seconds", "mana-drain", "sound", "sound-volume"));
        PARAMS.put(INPUT_HACK, List.of("range", "seconds", "slot-shuffle-seconds", "nausea-level", "title-seconds",
                "sound", "sound-volume"));
        PARAMS.put(SPECTATOR, List.of("seconds", "max-distance", "sound", "sound-volume"));
        PARAMS.put(REMOTE_CONTROL, List.of("range", "seconds", "aim-range", "walk-speed", "arrive-distance",
                "attack-range", "attack-interval", "title-seconds", "sound", "sound-volume"));
        PARAMS.put(BACKDOOR, List.of("mark-seconds", "ally-radius", "control-seconds", "hijack-seconds", "start-victim-cooldown",
                "sound", "sound-volume"));
        PARAMS.put(ADMIN_MODE, List.of("seconds", "silence-radius", "silence-seconds", "particle", "particle-count",
                "title-seconds", "sound", "sound-volume"));
        PARAMS.put(BOTNET, List.of("radius", "max-bots", "seconds", "leash-distance", "walk-speed", "attack-range",
                "attack-interval", "title-seconds", "sound", "sound-volume"));
        PARAMS.put(ADMIN_VIEW, List.of("radius", "look-range", "particle", "particle-count", "pulses-per-second"));
        PARAMS.put(OVERCLOCK, List.of("cooldown-multiplier", "mana-regen-multiplier"));
    }

    /** 서버 시작 때 한 번 호출된다. type 이름은 "raibit_" 로 시작하게 등록한다. 서버 기능은 쓰지 말고 등록만 한다. */
    public static void register(SkillRegistry registry) {
        registry.active(TP, RaibitSkills::tp);
        registry.active(KICK, RaibitSkills::kick);
        registry.active(FREEZE, RaibitSkills::freeze);
        registry.active(INPUT_HACK, RaibitSkills::inputHack);
        registry.active(SPECTATOR, RaibitSkills::spectator);
        registry.active(REMOTE_CONTROL, RaibitSkills::remoteControl);
        registry.active(BACKDOOR, RaibitSkills::backdoor);
        registry.active(ADMIN_MODE, RaibitSkills::adminMode);
        registry.active(BOTNET, RaibitSkills::botnet);
        registry.passive(ADMIN_VIEW, new PassiveSkillHandler() {
            @Override
            public void onTick(PassiveContext ctx) {
                adminView(ctx);
            }
        });
        registry.passive(OVERCLOCK, new PassiveSkillHandler() {
            @Override
            public double cooldownMultiplier(PassiveContext ctx, SkillDef skill) {
                return ctx.params().getDouble("cooldown-multiplier", 0.7);
            }

            @Override
            public double manaRegenMultiplier(PassiveContext ctx) {
                return ctx.params().getDouble("mana-regen-multiplier", 1.5);
            }
        });
        registry.listener(new RaibitListener(CLUB, BACKDOOR));
        registry.cleanup(p -> RaibitState.clearPlayer(p, SkillService.get() == null ? null : SkillService.get().cooldowns()),
                RaibitState::clearAll);
    }

    // ===== /tp =====

    private static boolean tp(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player t = ctx.crosshairTargetOrNotify(pr.getDouble("range", 40));
        if (t == null) return false;
        Location tl = t.getLocation();
        World w = tl.getWorld();
        Location dest = null;
        for (double[] s : RaibitMath.behindSpots(TerrainSafety.worldProbe(w), tl.getX(), tl.getY(), tl.getZ(), tl.getYaw(),
                pr.getDouble("behind-distance", 2), pr.getDouble("min-distance", 1), w.getMinHeight(), MapConfig.controlMaxDrop)) {
            Location l = new Location(w, s[0], s[1], s[2]);
            if (!w.hasCollisionsIn(standingBox(l))) {
                dest = l;
                break;
            }
        }
        if (dest == null) {
            ctx.send("tp-no-spot", "target", t.getName());
            return false;
        }
        Player c = ctx.caster();
        Vector look = t.getEyeLocation().toVector().subtract(dest.toVector().add(new Vector(0, c.getEyeHeight(), 0)));
        if (look.lengthSquared() > 1e-9) dest.setDirection(look);
        playSound(ctx, c.getLocation(), "ENTITY_ENDERMAN_TELEPORT");
        c.teleport(dest);
        c.setFallDistance(0);
        playSound(ctx, dest, "ENTITY_ENDERMAN_TELEPORT");
        ctx.send("tp-done", "target", t.getName());
        return true;
    }

    // ===== /kick =====

    private static boolean kick(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player t = ctx.crosshairTargetOrNotify(pr.getDouble("range", 25));
        if (t == null) return false;
        String caster = ctx.caster().getName();
        // 로비(안전 구역)로 옮기면 해킹 화면을 걸 수 없으므로 먼저 띄운다
        ctx.status().hackedScreen(t, ctx.message("kick-title", "caster", caster),
                ctx.message("kick-subtitle", "caster", caster), pr.getTicks("title-seconds", 2));
        playSound(ctx, t.getLocation(), "ENTITY_IRON_GOLEM_ATTACK");
        // /lobby 와 같은 곳: 월드 스폰 (config.yml 의 spawn.first)
        Location lobby = t.getWorld().getSpawnLocation().clone().add(0.5, 0, 0.5);
        lobby.setYaw(0);
        lobby.setPitch(0);
        t.teleport(lobby);
        t.setFallDistance(0);
        ctx.send(t, "kick-victim", "caster", caster);
        ctx.send("kick-done", "target", t.getName());
        return true;
    }

    // ===== /freeze =====

    private static boolean freeze(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player t = ctx.crosshairTargetOrNotify(pr.getDouble("range", 25));
        if (t == null) return false;
        int ticks = pr.getTicks("seconds", 3);
        if (!ctx.status().freeze(t, ticks)) return false;
        double drain = Math.max(0, pr.getDouble("mana-drain", 20));
        PlayerData td = PlayerManager.getInstance().getPlayerData(t.getUniqueId());
        if (td != null && drain > 0) {
            td.setCurrentMp(td.getCurrentMp() - drain);
            ctx.service().plugin().getStatManager().updateActionBar(t);
        }
        ctx.status().hackedScreen(t, ctx.message("freeze-title"), ctx.message("freeze-subtitle"), ticks);
        playSound(ctx, t.getLocation(), "BLOCK_GLASS_BREAK");
        String sec = SkillService.format(ticks / 20.0);
        ctx.send(t, "freeze-victim", "caster", ctx.caster().getName(), "mana", SkillService.format(drain));
        ctx.send("freeze-done", "target", t.getName(), "seconds", sec, "mana", SkillService.format(drain));
        return true;
    }

    // ===== 입력 해킹 =====

    private static boolean inputHack(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player t = ctx.crosshairTargetOrNotify(pr.getDouble("range", 25));
        if (t == null) return false;
        int ticks = pr.getTicks("seconds", 5);
        int shuffle = Math.max(1, pr.getTicks("slot-shuffle-seconds", 0.5));
        int nausea = pr.getInt("nausea-level", 1);
        RaibitState.Steer steer = new RaibitState.Steer(RaibitState.Mode.REVERSE, ctx.caster().getUniqueId(), 0);
        boolean ok = ctx.status().control(ctx.caster(), t, ticks, new ControlHandler() {
            @Override
            public void tick(ControlSession s) {
                if (s.elapsedTicks() % shuffle != 0) return;
                // 손에 든 칸 번호만 바꾼다 (아이템은 건드리지 않음)
                PlayerInventory inv = s.victim().getInventory();
                inv.setHeldItemSlot(RaibitMath.randomOtherSlot(inv.getHeldItemSlot(), ThreadLocalRandom.current().nextInt(8)));
            }

            @Override
            public void onEnd(ControlSession s) {
                RaibitState.removeSteer(s.victim(), steer);
                if (nausea > 0 && s.victim().isOnline()) s.victim().removePotionEffect(PotionEffectType.NAUSEA);
            }
        });
        if (!ok) {
            ctx.send("control-failed", "target", t.getName());
            return false;
        }
        steer.session = ctx.status().controlOf(t);
        RaibitState.putSteer(t, steer);
        if (nausea > 0) {
            t.addPotionEffect(new PotionEffect(PotionEffectType.NAUSEA, ticks + 20, nausea - 1, false, false, true));
        }
        ctx.status().hackedScreen(t, ctx.message("hack-title"), ctx.message("hack-subtitle"),
                Math.min(ticks, pr.getTicks("title-seconds", 2)));
        playSound(ctx, t.getLocation(), "BLOCK_NOTE_BLOCK_BIT");
        ctx.send(t, "hack-victim");
        ctx.send("hack-done", "target", t.getName(), "seconds", SkillService.format(ticks / 20.0));
        return true;
    }

    // ===== /gamemode spectator =====

    private static boolean spectator(SkillContext ctx) {
        Player c = ctx.caster();
        StatusService status = ctx.status();
        if (status.isTempGameMode(c) || c.getGameMode() == GameMode.SPECTATOR) {
            ctx.send("spectator-busy");
            return false;
        }
        SkillParams pr = ctx.params();
        int ticks = pr.getTicks("seconds", 5);
        double maxDist = pr.getDouble("max-distance", 40);
        Location castAt = c.getLocation().clone();
        // 원래 게임모드와 위치는 프레임워크가 PDC 에 저장한다 (서버가 꺼져도 다음 접속 때 복구).
        // 자동 복귀(ticks)는 쓰지 않고, 아래에서 도착 자리를 확인한 뒤 직접 되돌린다.
        status.tempGameMode(c, GameMode.SPECTATOR, 0);
        status.invulnerable(c, ticks);
        status.untargetable(c, ticks);
        playSound(ctx, castAt, "BLOCK_BEACON_ACTIVATE");
        ctx.send("spectator-start", "seconds", SkillService.format(ticks / 20.0));
        ctx.runLater(ticks, () -> {
            if (!c.isOnline() || !status.isTempGameMode(c)) return;
            c.setSpectatorTarget(null);
            boolean stay = isSafeLanding(c.getLocation(), castAt, maxDist);
            status.restoreGameMode(c, !stay);
            c.setFallDistance(0);
            if (stay) ctx.send("spectator-end");
            else ctx.send("spectator-returned");
        });
        return true;
    }

    /** 관전 모드가 끝난 자리에 그대로 서도 되는지 (블록 안 아님, 바닥 있음, 위험 블록 아님, 쓴 자리에서 너무 멀지 않음) */
    private static boolean isSafeLanding(Location at, Location castAt, double maxDist) {
        World w = at.getWorld();
        if (w == null || !w.equals(castAt.getWorld()) || at.distance(castAt) > maxDist) return false;
        if (!RaibitMath.canStand(TerrainSafety.worldProbe(w), at.getBlockX(), at.getBlockY(), at.getBlockZ(),
                w.getMinHeight(), MapConfig.controlMaxDrop)) return false;
        return !w.hasCollisionsIn(standingBox(at));
    }

    /** 발 위치 l 에 선 플레이어의 몸 크기 상자 */
    private static BoundingBox standingBox(Location l) {
        return new BoundingBox(l.getX() - 0.3, l.getY() + 0.01, l.getZ() - 0.3, l.getX() + 0.3, l.getY() + 1.8, l.getZ() + 0.3);
    }

    // ===== 원격 조종 =====

    private static boolean remoteControl(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player t = ctx.crosshairTargetOrNotify(pr.getDouble("range", 20));
        if (t == null) return false;
        int ticks = pr.getTicks("seconds", 4);
        double aimRange = pr.getDouble("aim-range", 30);
        double speed = pr.getDouble("walk-speed", 0.22);
        double arrive = pr.getDouble("arrive-distance", 1.0);
        double attackRange = pr.getDouble("attack-range", 3);
        int attackEvery = Math.max(1, pr.getTicks("attack-interval", 0.6));
        SkillTargets targets = ctx.targets();
        RaibitState.Steer steer = new RaibitState.Steer(RaibitState.Mode.STEER, ctx.caster().getUniqueId(), 0);
        steer.maxStep = Math.max(0.25, speed * 1.5); // 조종 속도 정도까지만 (본인 입력으로 더 빨리 못 감)
        boolean ok = ctx.status().control(ctx.caster(), t, ticks, new ControlHandler() {
            @Override
            public void tick(ControlSession s) {
                Player c = s.controller();
                Player v = s.victim();
                if (!c.getWorld().equals(v.getWorld())) {
                    s.end();
                    return;
                }
                // 공격 (시전자는 절대 공격하지 않음). lookAt 이 속도를 지우므로 걷기보다 먼저
                if (s.elapsedTicks() % attackEvery == 0) {
                    Player victimOf = nearestAttackable(targets, c, v, attackRange, Set.of(c.getUniqueId()));
                    if (victimOf != null) {
                        s.lookAt(victimOf.getEyeLocation());
                        RaibitState.forcedAttack(v, victimOf);
                    }
                }
                Vector d = aimPoint(c, aimRange).toVector().subtract(v.getLocation().toVector()).setY(0);
                if (d.length() <= arrive) {
                    s.stop();
                    steer.desired = null;
                    return;
                }
                s.walk(d, speed);
                steer.desired = horizontalDirection(v.getVelocity());
            }

            @Override
            public void onEnd(ControlSession s) {
                RaibitState.removeSteer(s.victim(), steer);
            }
        });
        if (!ok) {
            ctx.send("control-failed", "target", t.getName());
            return false;
        }
        steer.session = ctx.status().controlOf(t);
        RaibitState.putSteer(t, steer);
        String caster = ctx.caster().getName();
        ctx.status().hackedScreen(t, ctx.message("remote-title", "caster", caster),
                ctx.message("remote-subtitle", "caster", caster), Math.min(ticks, pr.getTicks("title-seconds", 2)));
        playSound(ctx, t.getLocation(), "ENTITY_ELDER_GUARDIAN_CURSE");
        ctx.send(t, "remote-victim", "caster", caster);
        ctx.send("remote-done", "target", t.getName(), "seconds", SkillService.format(ticks / 20.0));
        return true;
    }

    /** 시전자 조준선이 가리키는 지점 (블록에 닿은 곳, 없으면 range 앞) */
    private static Location aimPoint(Player c, double range) {
        RayTraceResult r = c.rayTraceBlocks(range);
        if (r != null) return r.getHitPosition().toLocation(c.getWorld());
        Location eye = c.getEyeLocation();
        return eye.add(eye.getDirection().multiply(range));
    }

    /** 속도의 수평 방향 (단위 벡터 {x, z}), 거의 멈춰 있으면 null */
    private static double[] horizontalDirection(Vector v) {
        double len = Math.hypot(v.getX(), v.getZ());
        if (len < 1e-3) return null;
        return new double[]{v.getX() / len, v.getZ() / len};
    }

    /**
     * 조종당하는 attacker 가 range 안에서 칠 가장 가까운 플레이어 (exclude 제외).
     * attacker 기준 정당한 대상(attacker 의 동아리원, OP/면역, 안전 구역 안, 관전/크리에이티브는 제외)이면서
     * 시전자(caster) 기준으로도 정당한 대상이어야 한다. (시전자의 동아리원을 치게 만들면 아군 피해가 되므로 제외)
     */
    private static Player nearestAttackable(SkillTargets targets, Player caster, Player attacker, double range,
                                            Set<UUID> exclude) {
        Player best = null;
        double bestD = range * range;
        Location at = attacker.getLocation();
        for (Player p : attacker.getWorld().getPlayers()) {
            if (exclude.contains(p.getUniqueId()) || p.equals(attacker)) continue;
            double d = p.getLocation().distanceSquared(at);
            if (d > bestD || !targets.isHostileTarget(attacker, p) || !targets.isHostileTarget(caster, p)) continue;
            best = p;
            bestD = d;
        }
        return best;
    }

    // ===== 백도어 =====

    private static boolean backdoor(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player c = ctx.caster();
        RaibitState.Backdoor mark = RaibitState.BACKDOORS.get(c.getUniqueId());
        Player v = mark == null ? null : ctx.service().plugin().getServer().getPlayer(mark.victim());
        if (mark == null || mark.expiresAtMillis() < System.currentTimeMillis() || v == null
                || !ctx.targets().isHostileTarget(c, v)) {
            if (mark != null && mark.expiresAtMillis() < System.currentTimeMillis()) RaibitState.BACKDOORS.remove(c.getUniqueId());
            ctx.send("backdoor-none");
            return false;
        }
        double allyRadius = pr.getDouble("ally-radius", 15);
        List<Player> mates = ctx.targets().alliesInRadius(v, v.getLocation(), allyRadius, false);
        if (mates.isEmpty()) {
            ctx.send("backdoor-no-ally", "target", v.getName(), "radius", SkillService.format(allyRadius));
            return false;
        }
        Player mate = mates.get(0);
        PlayerData vd = PlayerManager.getInstance().getPlayerData(v.getUniqueId());
        ClubSkillFile vf = vd == null || !vd.hasClub() ? null : SkillConfig.club(vd.getClub());
        SkillDef skill = vf == null ? null : RaibitMath.firstUnlocked(vf.skills.values(), vd.getLevel());
        if (skill == null) {
            ctx.send("backdoor-no-skill", "target", v.getName());
            return false;
        }
        // 조종으로 건다: 조종 면역/보호 규칙이 그대로 적용되고, 끝나면 조종 면역 시간이 생긴다
        if (!ctx.status().control(c, v, Math.max(1, pr.getTicks("control-seconds", 0.5)), s -> {})) {
            ctx.send("control-failed", "target", v.getName());
            return false;
        }
        ControlSession session = ctx.status().controlOf(v);
        // 편을 바꾼다: 강제로 쓴 스킬(늦게 터지는 폭발, 포탑 등 포함)이 hijack-seconds 동안 대상의 동아리원을 노리고 RAIBIT 쪽은 건드리지 않는다
        ctx.targets().hijack(v, c, pr.getTicks("hijack-seconds", 5) * 50L);
        boolean cast;
        try {
            session.lookAt(mate.getEyeLocation());
            Vector facing = mate.getEyeLocation().toVector().subtract(v.getEyeLocation().toVector());
            cast = session.castSkill(skill.id, facing);
        } finally {
            session.end();
        }
        String skillName = Messages.color(skill.name);
        // 스킬이 대상을 못 찾아 헛나가도(아군 피해 없음 규칙 등) 백도어는 쓴 것으로 본다. 대상의 스킬은 낭비된다
        if (pr.getBoolean("start-victim-cooldown", true)) {
            ctx.cooldowns().start(v.getUniqueId(), skill.key(), ctx.service().effectiveCooldown(v, skill));
        }
        RaibitState.BACKDOORS.remove(c.getUniqueId());
        playSound(ctx, v.getLocation(), "BLOCK_IRON_TRAPDOOR_OPEN");
        ctx.send(v, "backdoor-victim", "skill", skillName);
        if (cast) ctx.send("backdoor-done", "target", v.getName(), "ally", mate.getName(), "skill", skillName);
        else ctx.send("backdoor-wasted", "target", v.getName(), "ally", mate.getName(), "skill", skillName);
        return true;
    }

    // ===== sudo op (관리자 모드) =====

    private static boolean adminMode(SkillContext ctx) {
        Player c = ctx.caster();
        UUID id = c.getUniqueId();
        if (RaibitState.ADMIN.containsKey(id)) {
            ctx.send("sudo-already");
            return false; // 관리자 모드 중 쿨타임이 없어도 다시 써서 늘릴 수는 없다
        }
        SkillParams pr = ctx.params();
        int ticks = pr.getTicks("seconds", 10);
        double radius = pr.getDouble("silence-radius", 15);
        int silenceTicks = pr.getTicks("silence-seconds", 1.5);
        Particle particle = pr.getConstant(Particle.class, "particle", "TOTEM_OF_UNDYING");
        int count = pr.getInt("particle-count", 20);

        // 시작할 때 남아 있던 쿨타임. 끝날 때 관리자 모드 중에 쓴 스킬의 쿨타임을 이 상태로 되돌린다 (자기 자신 제외)
        Map<String, Long> snapshot = new HashMap<>();
        for (SkillDef s : ctx.clubFile().skills.values()) {
            if (!s.key().equals(ctx.skill().key())) snapshot.put(s.key(), ctx.cooldowns().remainingMillis(id, s.key()));
        }
        RaibitState.ADMIN.put(id, new RaibitState.AdminSession(System.currentTimeMillis(), snapshot));
        ctx.cooldowns().setDisabled(id, true);
        ctx.status().invulnerable(c, ticks);
        String sec = SkillService.format(ticks / 20.0);
        showTitle(c, ctx.message("sudo-title"), ctx.message("sudo-subtitle", "seconds", sec), pr.getTicks("title-seconds", 2));
        playSound(ctx, c.getLocation(), "UI_TOAST_CHALLENGE_COMPLETE");

        Set<UUID> told = new HashSet<>();
        int pulses = Math.max(1, (int) Math.ceil(ticks / 20.0));
        ctx.repeat(0, 20, pulses, i -> {
            if (!c.isOnline()) return;
            for (Player e : ctx.hostilesInRadius(radius)) {
                if (ctx.status().silence(e, silenceTicks) && told.add(e.getUniqueId())) ctx.actionBar(e, "sudo-silenced");
            }
            SkillEffects.particle(c.getLocation().add(0, 1, 0), particle, count, 0.6);
        });
        ctx.runLater(ticks, () -> {
            if (RaibitState.endAdmin(id, ctx.cooldowns(), System.currentTimeMillis()) && c.isOnline()) ctx.send("sudo-end");
        });
        return true;
    }

    // ===== 봇넷 =====

    private static boolean botnet(SkillContext ctx) {
        SkillParams pr = ctx.params();
        Player c = ctx.caster();
        double radius = pr.getDouble("radius", 12);
        int max = pr.getInt("max-bots", 3);
        int ticks = pr.getTicks("seconds", 6);
        double leash = pr.getDouble("leash-distance", 3);
        double speed = pr.getDouble("walk-speed", 0.25);
        double attackRange = pr.getDouble("attack-range", 3);
        int attackEvery = Math.max(1, pr.getTicks("attack-interval", 0.6));
        int titleTicks = Math.min(ticks, pr.getTicks("title-seconds", 2));
        SkillTargets targets = ctx.targets();

        // 가까운 순서. 조종 면역 등으로 걸리지 않는 사람은 건너뛰고 다음 사람으로 max 명까지 채운다
        List<Player> found = ctx.hostilesInRadius(radius);
        // 서로 공격하지 않도록 이번 봇넷의 좀비 PC 목록 (시전자 포함). 조종에 성공한 사람만 넣는다
        Set<UUID> excluded = new HashSet<>();
        excluded.add(c.getUniqueId());

        int count = 0;
        String caster = c.getName();
        for (Player bot : found) {
            if (count >= max) break;
            RaibitState.Steer steer = new RaibitState.Steer(RaibitState.Mode.LEASH, c.getUniqueId(), leash);
            boolean ok = ctx.status().control(c, bot, ticks, new ControlHandler() {
                @Override
                public void tick(ControlSession s) {
                    Player owner = s.controller();
                    Player v = s.victim();
                    if (!owner.getWorld().equals(v.getWorld())) {
                        s.end();
                        return;
                    }
                    if (s.elapsedTicks() % attackEvery == 0) {
                        Player prey = nearestAttackable(targets, owner, v, attackRange, excluded);
                        if (prey != null) {
                            s.lookAt(prey.getEyeLocation());
                            RaibitState.forcedAttack(v, prey);
                        }
                    }
                    Vector d = owner.getLocation().toVector().subtract(v.getLocation().toVector()).setY(0);
                    if (d.length() > leash) s.walk(d, speed);
                }

                @Override
                public void onEnd(ControlSession s) {
                    RaibitState.removeSteer(s.victim(), steer);
                }
            });
            if (!ok) continue;
            excluded.add(bot.getUniqueId());
            steer.session = ctx.status().controlOf(bot);
            RaibitState.putSteer(bot, steer);
            count++;
            ctx.status().hackedScreen(bot, ctx.message("botnet-title"), ctx.message("botnet-subtitle"), titleTicks);
            ctx.send(bot, "botnet-victim", "caster", caster);
            playSound(ctx, bot.getLocation(), "ENTITY_ZOMBIE_VILLAGER_CONVERTED");
        }
        if (count == 0) {
            ctx.send("botnet-none", "radius", SkillService.format(radius));
            return false;
        }
        ctx.send("botnet-done", "count", count);
        return true;
    }

    // ===== 패시브: 관리자 시야 =====

    private static void adminView(PassiveContext ctx) {
        Player viewer = ctx.player();
        SkillParams pr = ctx.params();
        double radius = pr.getDouble("radius", 20);
        double lookRange = pr.getDouble("look-range", 20);
        Particle particle = pr.getConstant(Particle.class, "particle", "ELECTRIC_SPARK");
        if (particle != null && particle.getDataType() != Void.class) particle = null; // 색 데이터가 필요한 파티클은 못 씀
        int count = Math.max(1, pr.getInt("particle-count", 6));
        int pulses = Math.max(1, Math.min(10, pr.getInt("pulses-per-second", 4)));
        Particle shown = particle;
        // 1초마다 불리므로 그 1초 동안 pulses 번 나누어 그린다 (주인 정리 때 자동 취소)
        ctx.repeat(0, Math.max(1, 20 / pulses), pulses, i -> {
            if (!viewer.isOnline()) return;
            if (shown != null) {
                for (Player e : ctx.hostilesInRadius(radius)) {
                    // viewer.spawnParticle: 이 플레이어에게만 보인다
                    viewer.spawnParticle(shown, e.getLocation().add(0, 1.0, 0), count, 0.3, 0.6, 0.3, 0);
                }
            }
            Player looked = ctx.targets().crosshair(viewer, viewer.getEyeLocation(), viewer.getEyeLocation().getDirection(), lookRange);
            if (looked != null) showTarget(ctx, viewer, looked);
        });
    }

    private static void showTarget(ClubContext ctx, Player viewer, Player looked) {
        PlayerData d = PlayerManager.getInstance().getPlayerData(looked.getUniqueId());
        if (d == null) return;
        ClubConfig.Club club = d.hasClub() ? ClubConfig.get(d.getClub()) : null;
        String clubName = club != null ? club.displayName() : ctx.message("view-no-club");
        ctx.actionBar(viewer, "view-target", "target", looked.getName(), "club", clubName,
                "hp", (int) Math.ceil(d.getCurrentHp()), "maxhp", (int) Math.ceil(d.getMaxHp()));
    }

    // ===== 공용 도우미 =====

    /** params 의 sound / sound-volume 으로 효과음 (def 는 yml 에 적은 기본 이름과 같게) */
    private static void playSound(SkillContext ctx, Location at, String def) {
        Sound s = ctx.params().getConstant(Sound.class, "sound", def);
        float volume = (float) ctx.params().getDouble("sound-volume", 1.0);
        if (volume > 0) SkillEffects.sound(at, s, volume);
    }

    /** 화면 가운데 제목 (문구는 이미 색상이 적용된 것) */
    private static void showTitle(Player p, String title, String subtitle, int ticks) {
        LegacyComponentSerializer s = LegacyComponentSerializer.legacySection();
        p.showTitle(Title.title(s.deserialize(title), s.deserialize(subtitle),
                Title.Times.times(Duration.ofMillis(100), Duration.ofMillis(Math.max(1, ticks) * 50L), Duration.ofMillis(300))));
    }
}
