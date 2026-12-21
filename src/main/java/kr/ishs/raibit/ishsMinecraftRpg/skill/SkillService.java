package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.Status;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.StatusService;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectType;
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
 * 스킬 프레임워크의 중심. 스킬 파일 읽기, 키트(동아리 스킬 또는 스태프 키트) 고르기,
 * 시전 확인(키트/경기 시간 해금/안전 구역/침묵/빙결/쿨타임/마나), 패시브 훅 호출, 핫바 아이템, 정리(cleanup)를 맡는다.
 * 어디서든 {@link #get()} 으로 받을 수 있다.
 */
public final class SkillService {

    /** 스태프 키트를 받을 수 있는 권한 (plugin.yml 기본값: OP). /스태프스킬 도 이 권한이 필요하다 */
    public static final String STAFF_PERMISSION = "ishsrpg.skill.staff";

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
    /** 스태프 키트를 받은 플레이어 표시 (플레이어 데이터에 저장) */
    private final NamespacedKey staffKitKey;
    /** 마지막으로 본 해금 단계 (풀린 등급 수). -1 이면 아직 모름 */
    private int lastStage = -1;
    /** 지금 주고 있는 스킬 피해: 피해자 → 그 피해의 상한 (공격 패시브가 스킬 피해를 늘리지 못하게) */
    private final Map<UUID, Double> skillDamageInFlight = new ConcurrentHashMap<>();

    public SkillService(IshsMinecraftRpg plugin, SkillRegistry registry) {
        this.plugin = plugin;
        this.log = plugin.getLogger();
        this.registry = registry;
        this.status = new StatusService(plugin);
        this.targets = new SkillTargets(status);
        this.status.setTargets(targets);
        this.tasks = new SkillTasks(plugin);
        this.hotbar = new SkillHotbar(plugin);
        this.staffKitKey = new NamespacedKey(plugin, "staff_skill_kit");
        this.targets.setFestival(plugin::festival);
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
        tickers.add(Bukkit.getScheduler().runTaskTimer(plugin, this::tickUnlocks, 20L, 20L));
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
        SkillTiers.load(plugin.getConfig().getConfigurationSection("skills"), log);
        lastStage = -1;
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

    // ===== 키트 / 자격 / 해금 =====

    private FestivalGame festival() {
        return plugin.festival();
    }

    /**
     * p 가 스태프 키트를 켜 두었고 스태프 권한이 있는지. 진행 중인 경기의 참가자(동아리 팀으로 등록됨)는 스태프 키트 대신
     * 자기 동아리 스킬을 쓴다: 경기 편과 스킬 편이 어긋나지 않게 (경기가 끝나고 초기화되면 다시 스태프 키트).
     */
    public boolean hasStaffKit(Player p) {
        if (!p.hasPermission(STAFF_PERMISSION)
                || !p.getPersistentDataContainer().has(staffKitKey, PersistentDataType.BYTE)) return false;
        FestivalGame f = festival();
        return f == null || f.match.team(p.getUniqueId()) == null;
    }

    /** /스태프스킬 로 받은 표시가 있는지 (경기 참가 중이라 지금은 동아리 스킬을 쓰고 있어도 true) */
    public boolean hasStaffKitFlag(Player p) {
        return p.getPersistentDataContainer().has(staffKitKey, PersistentDataType.BYTE);
    }

    /** 스태프 키트 켜기/끄기 (플레이어 데이터에 저장되어 다시 접속해도 남는다). 핫바를 바로 다시 맞춘다 */
    public void setStaffKit(Player p, boolean on) {
        if (on) p.getPersistentDataContainer().set(staffKitKey, PersistentDataType.BYTE, (byte) 1);
        else p.getPersistentDataContainer().remove(staffKitKey);
        cleanup(p, CleanupReason.KIT_CHANGE);
        refresh(p);
    }

    /**
     * p 가 쓰는 스킬 키트. 스태프 키트를 켠 스태프는 동아리와 상관없이 스태프 키트, 아니면 자기 동아리 파일.
     * 스태프 키트 파일(staff-kit: true)은 그 동아리원에게 주지 않는다. 없으면 null.
     */
    public ClubSkillFile kitOf(Player p) {
        if (hasStaffKit(p)) {
            ClubSkillFile staff = SkillConfig.staffKit();
            if (staff != null) return staff;
        }
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null || !pd.hasClub()) return null;
        ClubSkillFile file = SkillConfig.club(pd.getClub());
        return file == null || file.staffKit ? null : file;
    }

    /**
     * 지금 스킬 아이템을 가지고 쓸 수 있는 상태인지: 인증을 마쳤고, 살아 있고, 관전 모드가 아니고(스킬이 건 임시
     * 관전은 예외), 이번 경기에서 탈락하지 않았다.
     */
    public boolean eligible(Player p) {
        if (!p.isOnline() || !plugin.getAuthManager().isAuthenticated(p)) return false;
        if (p.getGameMode() == GameMode.SPECTATOR && !status.isTempGameMode(p)) return false;
        FestivalGame f = festival();
        return f == null || !f.match.eliminated(p.getUniqueId());
    }

    /** 경기 시작 뒤 지난 시간(밀리초). 경기가 없거나 끝났으면 0 → 해금 시각 0분인 기본기만 쓸 수 있다 */
    public long roundElapsedMillis() {
        FestivalGame f = festival();
        return f == null ? 0 : f.roundElapsedMillis();
    }

    /** 경기 시간으로 이 스킬이 풀렸는지 (등급 없는 스태프 키트 스킬은 언제나) */
    public boolean isUnlocked(SkillDef def) {
        return SkillTiers.unlocked(def.tier, roundElapsedMillis());
    }

    /** 1초마다: 해금 단계가 바뀌면 핫바를 다시 맞추고, 새로 풀린 등급을 알린다 */
    private void tickUnlocks() {
        long elapsed = roundElapsedMillis();
        int stage = SkillTiers.stage(elapsed);
        if (stage == lastStage) return;
        int before = lastStage;
        lastStage = stage;
        refreshAll();
        if (before < 0 || stage <= before || elapsed <= 0) return;
        for (SkillTier tier : SkillTier.values()) {
            long at = SkillTiers.unlockMillis(tier);
            // 이번에 새로 풀린 등급만 (0분 등급은 경기 시작 안내로 충분하다)
            if (at <= 0 || !SkillTiers.unlocked(tier, elapsed) || SkillTiers.stage(at) <= before) continue;
            announceUnlock(tier);
        }
    }

    private void announceUnlock(SkillTier tier) {
        SkillTiers.Settings set = SkillTiers.of(tier);
        Sound sound = SkillParams.constant(Sound.class, set.unlockSound());
        for (Player p : Bukkit.getOnlinePlayers()) {
            ClubSkillFile kit = kitOf(p);
            if (kit == null || kit.staffKit || !eligible(p)) continue;
            SkillDef unlocked = null;
            for (SkillDef d : kit.skills.values()) if (d.tier == tier) unlocked = d;
            if (unlocked == null) continue;
            p.showTitle(net.kyori.adventure.title.Title.title(
                    legacy(Messages.get("skill.unlock-title", "tier", Messages.color(set.label()))),
                    legacy(Messages.get("skill.unlock-subtitle", "skill", Messages.color(unlocked.name),
                            "minutes", set.unlockMinutes())),
                    net.kyori.adventure.title.Title.Times.times(java.time.Duration.ofMillis(300),
                            java.time.Duration.ofMillis(2500), java.time.Duration.ofMillis(500))));
            Messages.send(p, "skill.unlocked", "tier", Messages.color(set.label()), "skill", Messages.color(unlocked.name),
                    "slot", unlocked.slot + 1);
            if (sound != null) p.playSound(p.getLocation(), sound, 1f, 1f);
        }
    }

    private static net.kyori.adventure.text.Component legacy(String text) {
        return net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer.legacySection().deserialize(text);
    }

    /** /축제 초기화: 모든 일시 상태(포탑, 조종, 임시 게임모드 등)와 모든 사람의 쿨타임을 지운다 */
    public void resetForNewRound() {
        cleanupAll(CleanupReason.RESET);
        cooldowns.clearEveryone();
        lastStage = -1;
    }

    // ===== 시전 =====

    /** 손에 든 스킬 아이템으로 쓰는 일반 시전. 모든 확인을 거친다. @return 발동했으면 true */
    public boolean tryCast(Player p, SkillDef def) {
        return cast(p, def, false, null);
    }

    /**
     * 강제 시전: owner 의 키트에서 skillId 스킬을 쿨타임/마나/침묵/빙결/해금 시간을 무시하고 쓰게 한다.
     * 안전 구역 안에서는 강제 시전도 되지 않는다. facing 이 있으면 그 방향으로 쓴다(null 이면 보는 방향).
     * 마나를 쓰지 않고 쿨타임도 시작하지 않는다. @return 발동했으면 true
     */
    public boolean forceCast(Player owner, String skillId, Vector facing) {
        ClubSkillFile kit = kitOf(owner);
        SkillDef def = kit == null ? null : kit.skills.get(skillId);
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

        if (!eligible(p)) {
            if (!forced) refresh(p); // 관전, 탈락, 인증 전: 아이템을 거둔다
            return false;
        }
        if (!forced) {
            ClubSkillFile kit = kitOf(p);
            if (kit == null || !kit.club.equals(def.club)) {
                ClubConfig.Club c = ClubConfig.get(def.club);
                Messages.send(p, "skill.wrong-club", "club", c == null ? def.club : c.displayName());
                refresh(p);
                return false;
            }
            long elapsed = roundElapsedMillis();
            if (!SkillTiers.unlocked(def.tier, elapsed)) {
                FestivalGame f = festival();
                boolean running = f != null && f.match.running();
                Messages.send(p, running ? "skill.locked-time" : "skill.locked-no-round", "skill", name,
                        "minutes", SkillTiers.of(def.tier).unlockMinutes(),
                        "time", SkillTiers.clock(SkillTiers.millisLeft(def.tier, elapsed)));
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
            tierFlourish(p, def);
        }
        return ok;
    }

    /** 등급마다 다른 시전 효과음. 궁극기는 주변 사람에게 경고도 띄운다 (config.yml 의 skills.tiers) */
    private void tierFlourish(Player p, SkillDef def) {
        if (def.tier == null) return;
        SkillTiers.Settings set = SkillTiers.of(def.tier);
        Sound sound = SkillParams.constant(Sound.class, set.castSound());
        Location at = p.getLocation();
        if (sound != null && at.getWorld() != null) at.getWorld().playSound(at, sound, set.castVolume(), set.castPitch());
        double radius = SkillTiers.ultimateWarningRadius();
        if (def.tier != SkillTier.ULTIMATE || radius <= 0 || at.getWorld() == null) return;
        String text = Messages.get("skill.ultimate-warning", "caster", p.getName(), "skill", Messages.color(def.name));
        for (Player q : at.getWorld().getPlayers()) {
            if (q.equals(p) || q.getLocation().distanceSquared(at) > radius * radius) continue;
            actionBar(q, text);
        }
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

    /**
     * caster 가 target 에게 스킬 피해. 정당한 대상이 아니거나 무적이면 false.
     * 공격 쪽 패시브(치명타, 플루의 날 등)는 스킬 피해를 늘리지 못한다 (줄이는 패시브는 적용된다).
     */
    public boolean damage(Player caster, Player target, double amount) {
        return dealDamage(caster, target, amount) > 0;
    }

    /**
     * {@link #damage} 와 같고, 실제로 깎인 커스텀 HP 를 돌려준다. 다른 규칙(축제 PvP, 귀류법, 무적 등)이 피해를 막았으면 0.
     * 갑옷/저항/관성으로 줄어든 피해, 남은 HP 보다 큰 피해는 실제로 깎인 만큼만 센다.
     */
    public double dealDamage(Player caster, Player target, double amount) {
        if (amount <= 0 || !targets.isHostileTarget(caster, target)) return 0;
        if (status.has(target, Status.INVULNERABLE)) return 0;
        PlayerData pd = PlayerManager.getInstance().getPlayerData(target.getUniqueId());
        if (pd == null) return 0;
        double before = pd.getCurrentHp();
        target.setNoDamageTicks(0);
        UUID id = target.getUniqueId();
        Double outer = skillDamageInFlight.put(id, amount);
        try {
            target.damage(amount, caster);
        } finally {
            if (outer == null) skillDamageInFlight.remove(id);
            else skillDamageInFlight.put(id, outer);
        }
        double now = target.isDead() ? Math.min(0, pd.getCurrentHp()) : pd.getCurrentHp();
        return Math.max(0, Math.min(before, before - now));
    }

    /** 지금 victim 이 받는 피해가 스킬 피해라면 그 상한, 아니면 null (SkillListener 가 쓴다) */
    Double skillDamageLimit(Player victim) {
        return skillDamageInFlight.get(victim.getUniqueId());
    }

    /** 지금 victim 이 받는 피해가 스킬 피해인지 (근접/화살에만 붙는 효과가 확인한다) */
    public boolean isSkillDamage(Player victim) {
        return skillDamageInFlight.containsKey(victim.getUniqueId());
    }

    /** 스킬 피해가 들어간 상대에게 hit-effects 를 건다 (같은 효과가 더 세거나 길면 그대로 둔다) */
    public void applyHitEffects(Player target, SkillDef def) {
        for (HitEffect e : def.hitEffects) {
            PotionEffectType type = SkillParams.constant(PotionEffectType.class, e.effect());
            if (type == null) {
                if (warnedHooks.add("effect#" + def.key() + "#" + e.effect()))
                    log.warning("[skills/" + def.file + "] skills." + def.id + ".hit-effects: 포션 효과 '" + e.effect() + "' 을(를) 찾을 수 없습니다.");
                continue;
            }
            target.addPotionEffect(new org.bukkit.potion.PotionEffect(type,
                    Math.max(1, (int) Math.round(e.seconds() * 20)), Math.max(0, e.level() - 1)));
        }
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

    /** p 에게 적용되는 패시브들 (지금 쓰는 키트의 패시브 중 코드가 등록된 것. 관전/탈락/인증 전이면 없음) */
    public List<ActivePassive> passivesOf(Player p) {
        List<ActivePassive> out = new ArrayList<>();
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null || !eligible(p)) return out;
        ClubSkillFile file = kitOf(p);
        if (file == null) return out;
        for (PassiveDef def : file.passives.values()) {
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

    /**
     * 플레이어끼리 피해: 공격자 패시브 → 피해자 패시브 순서로 피해량을 바꾼다.
     * 스킬 피해는 공격자 패시브 단계에서 원래 값을 넘지 못하게 자른 뒤 피해자 패시브(관성 등)를 적용한다.
     */
    public double applyDamageHooks(Player attacker, Player victim, double damage, EntityDamageByEntityEvent event) {
        double d = damage;
        for (ActivePassive ap : passivesOf(attacker)) {
            try {
                d = ap.handler.onDamageDealt(ap.ctx, victim, d, event);
            } catch (RuntimeException e) {
                warnHook(ap, "onDamageDealt", e);
            }
        }
        Double limit = skillDamageLimit(victim);
        if (limit != null) d = Math.min(d, Math.min(damage, limit));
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
