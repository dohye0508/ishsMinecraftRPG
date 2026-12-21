package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.Status;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.StatusService;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * 스킬 프레임워크의 중심. 스킬 파일 읽기, 시전 확인(동아리/레벨/안전 구역/침묵/빙결/쿨타임/마나),
 * 패시브 훅 호출, 핫바 아이템, 정리(cleanup)를 맡는다. 어디서든 {@link #get()} 으로 받을 수 있다.
 */
public final class SkillService {

    private static SkillService instance;

    private final IshsMinecraftRpg plugin;
    private final Logger log;
    private final SkillRegistry registry;
    private final SkillCooldowns cooldowns = new SkillCooldowns();
    private final StatusService status;
    private final SkillTargets targets;
    private final SkillTasks tasks;
    private final SkillHotbar hotbar;
    private final Set<String> warnedHooks = ConcurrentHashMap.newKeySet();
    private final List<BukkitTask> tickers = new ArrayList<>();
    /** 스킬 문구를 액션바에 띄운 플레이어 → 평소 HP/MP 액션바를 다시 보여 줄 시각(밀리초) */
    private final Map<UUID, Long> actionBarHeldUntil = new ConcurrentHashMap<>();

    public SkillService(IshsMinecraftRpg plugin, SkillRegistry registry) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.registry = registry;
        this.status = new StatusService(plugin);
        this.targets = new SkillTargets(status);
        this.status.setTargets(targets);
        this.tasks = new SkillTasks(plugin);
        this.hotbar = new SkillHotbar(plugin);
        instance = this;
    }

    /** 실행 중인 스킬 서비스 (플러그인이 켜지기 전이면 null) */
    public static SkillService get() {
        return instance;
    }

    public IshsMinecraftRpg plugin() { return plugin; }
    public SkillRegistry registry() { return registry; }
    public SkillCooldowns cooldowns() { return cooldowns; }
    public StatusService status() { return status; }
    public SkillTargets targets() { return targets; }
    public SkillTasks tasks() { return tasks; }
    public SkillHotbar hotbar() { return hotbar; }

    /** 소수점이 필요 없으면 정수로 보여 준다 (5.0 → "5", 2.5 → "2.5") */
    public static String format(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9) return String.valueOf((long) Math.rint(v));
        return String.valueOf(Math.round(v * 10.0) / 10.0);
    }

    // ===== 시작 / 읽기 =====

    /** 매 틱(상태/조종)과 매초(패시브) 작업을 시작한다 */
    public void start() {
        tickers.add(Bukkit.getScheduler().runTaskTimer(plugin, status::tick, 1L, 1L));
        tickers.add(Bukkit.getScheduler().runTaskTimer(plugin, this::tickPassives, 20L, 20L));
    }

    /**
     * 모든 동아리의 skills/&lt;동아리&gt;.yml 을 다시 읽는다. (일시 상태를 먼저 모두 정리한 뒤 접속자 핫바를 다시 맞춘다)
     */
    public void reload() {
        cleanupAll(CleanupReason.RELOAD);
        SkillParams.resetWarnings();
        warnedHooks.clear();
        List<ClubSkillFile> files = new ArrayList<>();
        for (ClubConfig.Club club : ClubConfig.all()) {
            String path = SkillConfig.pathFor(club.id);
            if (!new File(plugin.getDataFolder(), path).exists() && plugin.getResource(path) == null) {
                log.warning("[skills/" + SkillConfig.fileNameFor(club.id) + "] 파일이 없어 " + club.id + " 동아리는 스킬이 없습니다.");
                continue;
            }
            ClubSkillFile file = SkillConfig.parse(club.id, plugin.loadYaml(path), log);
            for (SkillDef s : file.skills.values()) {
                if (registry.activeHandler(s.type) == null) {
                    log.warning("[skills/" + file.file + "] skills." + s.id + ": type '" + s.type
                            + "' 에 연결된 코드가 없습니다. 사용하면 '준비 중' 안내만 나옵니다.");
                }
            }
            for (PassiveDef pdef : file.passives.values()) {
                if (registry.passiveHandler(pdef.type) == null) {
                    log.warning("[skills/" + file.file + "] passives." + pdef.id + ": type '" + pdef.type
                            + "' 에 연결된 코드가 없어 적용되지 않습니다.");
                }
            }
            files.add(file);
        }
        SkillConfig.set(files);
        refreshAll();
    }

    /** 접속자 전원의 핫바를 다시 맞춘다 */
    public void refreshAll() {
        for (Player p : Bukkit.getOnlinePlayers()) refresh(p);
    }

    /** 스킬 서비스가 켜져 있으면 p 의 핫바를 다시 맞춘다 (다른 패키지에서 동아리/레벨을 바꾼 뒤 부른다) */
    public static void refreshIfRunning(Player p) {
        if (instance != null && p != null && p.isOnline()) instance.refresh(p);
    }

    /** 한 명의 핫바를 다시 맞춘다 (접속, 동아리 가입/변경, 레벨 변화 때) */
    public void refresh(Player p) {
        try {
            hotbar.refresh(p);
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "[스킬] " + p.getName() + " 의 핫바를 맞추지 못했습니다", e);
        }
    }

    // ===== 시전 =====

    /** 손에 든 스킬 아이템으로 쓰는 일반 시전. 모든 확인을 거친다. @return 발동했으면 true */
    public boolean tryCast(Player p, SkillDef def) {
        return cast(p, def, false, null);
    }

    /**
     * 강제 시전: owner 의 동아리 파일에서 skillId 스킬을 쿨타임/마나/침묵/빙결/해금 레벨을 무시하고 쓰게 한다.
     * 안전 구역 안에서는 강제 시전도 되지 않는다. facing 이 있으면 그 방향으로 쓴다(null 이면 보는 방향).
     * 마나를 쓰지 않고 쿨타임도 시작하지 않는다. @return 발동했으면 true
     */
    public boolean forceCast(Player owner, String skillId, Vector facing) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(owner.getUniqueId());
        if (pd == null || !pd.hasClub()) return false;
        SkillDef def = SkillConfig.skill(pd.getClub(), skillId);
        return def != null && cast(owner, def, true, facing);
    }

    /** 강제 시전 (스킬 정의로 지정). 다른 동아리 스킬도 쓸 수 있다 */
    public boolean forceCast(Player owner, SkillDef def, Vector facing) {
        return def != null && cast(owner, def, true, facing);
    }

    private boolean cast(Player p, SkillDef def, boolean forced, Vector facing) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null || !p.isOnline() || p.isDead()) return false;
        ClubSkillFile file = SkillConfig.club(def.club);
        if (file == null) return false;
        String name = Messages.color(def.name);

        if (!forced) {
            if (!def.club.equals(pd.getClub())) {
                ClubConfig.Club c = ClubConfig.get(def.club);
                Messages.send(p, "skill.wrong-club", "club", c == null ? def.club : c.displayName());
                return false;
            }
            if (pd.getLevel() < def.unlockLevel) {
                Messages.send(p, "skill.locked-level", "skill", name, "level", def.unlockLevel);
                return false;
            }
        }
        if (MapConfig.isSafeZone(p.getLocation())) {
            if (!forced) Messages.send(p, "skill.in-safe-zone");
            return false;
        }
        if (!forced) {
            if (status.has(p, Status.FREEZE)) {
                Messages.send(p, "skill.frozen");
                return false;
            }
            if (status.has(p, Status.SILENCE)) {
                Messages.send(p, "skill.silenced");
                return false;
            }
            int remain = cooldowns.remainingSeconds(p.getUniqueId(), def.key());
            if (remain > 0) {
                Messages.send(p, "skill.cooldown", "skill", name, "seconds", remain);
                return false;
            }
            if (pd.getCurrentMp() < def.mana) {
                Messages.send(p, "skill.no-mana", "mana", format(def.mana), "current", (int) pd.getCurrentMp());
                return false;
            }
        }

        ActiveSkillHandler handler = registry.activeHandler(def.type);
        if (handler == null) {
            if (!forced) Messages.send(p, "skill.not-implemented", "skill", name);
            return false;
        }

        boolean ok;
        try {
            ok = handler.cast(new SkillContext(this, p, pd, file, def, forced, facing));
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "[스킬] " + def.key() + " (type " + def.type + ") 실행 중 오류", e);
            ok = false;
        }
        if (ok && !forced) {
            pd.setCurrentMp(pd.getCurrentMp() - def.mana);
            cooldowns.start(p.getUniqueId(), def.key(), effectiveCooldown(p, def));
        }
        return ok;
    }

    /** 패시브 배율을 적용한 쿨타임(초) */
    public double effectiveCooldown(Player p, SkillDef def) {
        double m = 1.0;
        for (ActivePassive ap : passivesOf(p)) {
            try {
                m *= ap.handler.cooldownMultiplier(ap.ctx, def);
            } catch (RuntimeException e) {
                warnHook(ap, "cooldownMultiplier", e);
            }
        }
        return Math.max(0.0, def.cooldown * Math.max(0.0, m));
    }

    /** 손에 든 스킬 아이템의 스킬 (없으면 null) */
    public SkillDef heldSkill(Player p) {
        ItemStack item = p.getInventory().getItemInMainHand();
        return SkillConfig.skill(hotbar.skillKeyOf(item));
    }

    /** 스킬의 남은 쿨타임(초, 올림) */
    public int remainingCooldownSeconds(Player p, SkillDef def) {
        return def == null ? 0 : cooldowns.remainingSeconds(p.getUniqueId(), def.key());
    }

    // ===== 액션바 =====

    /** 스킬 문구를 p 의 액션바에 띄운다. config.yml 의 skills.action-bar-seconds 동안 평소 HP/MP 액션바가 덮어쓰지 않는다 */
    public void actionBar(Player p, String text) {
        actionBarHeldUntil.put(p.getUniqueId(), System.currentTimeMillis() + Math.round(MapConfig.skillActionBarSeconds * 1000.0));
        p.sendActionBar(net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(text));
    }

    /** 스킬 문구가 아직 액션바에 떠 있어야 하는지 (StatManager 의 주기적인 HP/MP 액션바가 확인한다) */
    public static boolean isActionBarHeld(Player p) {
        SkillService s = instance;
        if (s == null || p == null) return false;
        Long until = s.actionBarHeldUntil.get(p.getUniqueId());
        if (until == null) return false;
        if (until > System.currentTimeMillis()) return true;
        s.actionBarHeldUntil.remove(p.getUniqueId(), until);
        return false;
    }

    // ===== 피해 / 회복 =====

    /** caster 가 target 에게 스킬 피해. 정당한 대상이 아니거나 무적이면 false */
    public boolean damage(Player caster, Player target, double amount) {
        if (amount <= 0 || !targets.isHostileTarget(caster, target)) return false;
        if (status.has(target, Status.INVULNERABLE)) return false;
        target.setNoDamageTicks(0);
        target.damage(amount, caster);
        return true;
    }

    /** 커스텀 HP 회복. 실제 회복량 */
    public double heal(Player target, double amount) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(target.getUniqueId());
        if (pd == null || amount <= 0 || target.isDead()) return 0;
        double before = pd.getCurrentHp();
        pd.setCurrentHp(before + amount);
        plugin.getStatManager().updateHealthBar(target);
        plugin.getStatManager().updateActionBar(target);
        return pd.getCurrentHp() - before;
    }

    // ===== 패시브 =====

    /** 적용 중인 패시브 하나 */
    public static final class ActivePassive {
        public final PassiveDef def;
        public final PassiveSkillHandler handler;
        public final PassiveContext ctx;

        ActivePassive(PassiveDef def, PassiveSkillHandler handler, PassiveContext ctx) {
            this.def = def;
            this.handler = handler;
            this.ctx = ctx;
        }
    }

    /** p 에게 적용되는 패시브들 (동아리 소속 + unlock-level 이상 + 코드가 등록된 것) */
    public List<ActivePassive> passivesOf(Player p) {
        List<ActivePassive> out = new ArrayList<>();
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null || !pd.hasClub()) return out;
        ClubSkillFile file = SkillConfig.club(pd.getClub());
        if (file == null) return out;
        for (PassiveDef def : file.passives.values()) {
            if (pd.getLevel() < def.unlockLevel) continue;
            PassiveSkillHandler h = registry.passiveHandler(def.type);
            if (h != null) out.add(new ActivePassive(def, h, new PassiveContext(this, p, pd, file, def)));
        }
        return out;
    }

    /** 초당 마나 재생 배율 (RpgUpdateTask 가 쓴다) */
    public double manaRegenMultiplier(Player p) {
        double m = 1.0;
        for (ActivePassive ap : passivesOf(p)) {
            try {
                m *= ap.handler.manaRegenMultiplier(ap.ctx);
            } catch (RuntimeException e) {
                warnHook(ap, "manaRegenMultiplier", e);
            }
        }
        return Math.max(0.0, m);
    }

    /** 플레이어끼리 피해: 공격자 패시브 → 피해자 패시브 순서로 피해량을 바꾼다 */
    public double applyDamageHooks(Player attacker, Player victim, double damage, EntityDamageByEntityEvent event) {
        double d = damage;
        for (ActivePassive ap : passivesOf(attacker)) {
            try {
                d = ap.handler.onDamageDealt(ap.ctx, victim, d, event);
            } catch (RuntimeException e) {
                warnHook(ap, "onDamageDealt", e);
            }
        }
        for (ActivePassive ap : passivesOf(victim)) {
            try {
                d = ap.handler.onDamageTaken(ap.ctx, attacker, d, event);
            } catch (RuntimeException e) {
                warnHook(ap, "onDamageTaken", e);
            }
        }
        return Math.max(0.0, d);
    }

    /** 포션 효과 지속시간(틱)을 패시브로 바꾼다 */
    public int applyPotionHooks(Player p, PotionEffect effect, int ticks) {
        int t = ticks;
        for (ActivePassive ap : passivesOf(p)) {
            try {
                t = ap.handler.potionDurationTicks(ap.ctx, effect, t);
            } catch (RuntimeException e) {
                warnHook(ap, "potionDurationTicks", e);
            }
        }
        return t;
    }

    private void tickPassives() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            for (ActivePassive ap : passivesOf(p)) {
                try {
                    ap.handler.onTick(ap.ctx);
                } catch (RuntimeException e) {
                    warnHook(ap, "onTick", e);
                }
            }
        }
    }

    private void warnHook(ActivePassive ap, String hook, RuntimeException e) {
        if (warnedHooks.add(ap.def.key() + "#" + hook)) {
            log.log(Level.WARNING, "[스킬] 패시브 " + ap.def.key() + " (type " + ap.def.type + ") 의 " + hook + " 오류", e);
        }
    }

    // ===== 정리 =====

    /** 플레이어 한 명의 스킬 일시 상태를 모두 정리한다 (나가기, 죽음) */
    public void cleanup(Player p, CleanupReason reason) {
        try {
            status.cleanup(p, reason);
        } catch (RuntimeException e) {
            log.log(Level.WARNING, "[스킬] " + p.getName() + " 상태 정리 중 오류", e);
        }
        tasks.cancel(p.getUniqueId());
        targets.clearHijacks(p);
        cooldowns.setDisabled(p.getUniqueId(), false);
        actionBarHeldUntil.remove(p.getUniqueId());
        for (Consumer<Player> c : registry.playerCleanups()) {
            try {
                c.accept(p);
            } catch (RuntimeException e) {
                log.log(Level.WARNING, "[스킬] 동아리 정리 훅 오류", e);
            }
        }
    }

    /** 모두 정리 (플러그인 종료, 설정리로드) */
    public void cleanupAll(CleanupReason reason) {
        for (Player p : Bukkit.getOnlinePlayers()) cleanup(p, reason);
        tasks.cancelAll();
        targets.clearAllHijacks();
        status.cleanupAll();
        for (Runnable r : registry.globalCleanups()) {
            try {
                r.run();
            } catch (RuntimeException e) {
                log.log(Level.WARNING, "[스킬] 동아리 전체 정리 훅 오류", e);
            }
        }
    }

    /** 플러그인 종료 */
    public void shutdown() {
        cleanupAll(CleanupReason.DISABLE);
        for (BukkitTask t : tickers) t.cancel();
        tickers.clear();
    }
}
