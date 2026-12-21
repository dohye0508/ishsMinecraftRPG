package kr.ishs.raibit.ishsMinecraftRpg.skill.status;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.skill.CleanupReason;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTargets;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Level;

/**
 * 스킬 상태 효과: 침묵, 빙결, 무적, 대상 지정 불가, 조종, 해킹 화면, 임시 게임모드.
 * 동아리 코드는 {@code ctx.status()} 로 이 객체를 받아 쓴다.
 *
 * <p>안전 규칙 (이 클래스가 항상 지킨다)</p>
 * <ul>
 *   <li>방해 효과(침묵/빙결/해킹 화면/조종)는 OP, ishsrpg.skill.immune 권한자, 안전 구역 안의 플레이어에게 걸리지 않는다 (false 를 돌려준다).</li>
 *   <li>조종 중 이동은 지형 안전 규칙을 따른다. 피해자가 안전 구역에 들어가면 조종이 바로 끝난다.</li>
 *   <li>조종이 끝나면 피해자는 config.yml 의 skills.control-immunity-seconds 초 동안 다시 조종당하지 않는다.</li>
 *   <li>모든 상태는 나가기/죽음/플러그인 종료/설정리로드 때 풀린다. 임시 게임모드는 서버가 꺼져도 다음 접속 때 되돌린다.</li>
 * </ul>
 */
public final class StatusService {

    private final Plugin plugin;
    private SkillTargets targets;
    private final TempGameMode tempGameMode;

    /** 이 서비스가 센 틱 (매 틱 1씩 증가) */
    private long now;
    private final Map<UUID, EnumMap<Status, Long>> until = new HashMap<>();
    private final Map<UUID, ControlSession> controls = new HashMap<>();
    private final Map<UUID, Long> controlImmuneUntil = new HashMap<>();
    private final Map<UUID, BukkitTask> gameModeTasks = new HashMap<>();

    public StatusService(Plugin plugin) {
        this.plugin = plugin;
        this.tempGameMode = new TempGameMode(plugin);
    }

    /** SkillService 가 만들 때 한 번 연결한다 */
    public void setTargets(SkillTargets targets) {
        this.targets = targets;
    }

    // ===== 일반 상태 =====

    /** 침묵 (스킬 사용 불가). 보호 대상이면 false */
    public boolean silence(Player target, int ticks) {
        return apply(target, Status.SILENCE, ticks);
    }

    /** 빙결 (이동과 스킬 사용 불가). 보호 대상이면 false */
    public boolean freeze(Player target, int ticks) {
        if (!apply(target, Status.FREEZE, ticks)) return false;
        Vector v = target.getVelocity();
        target.setVelocity(new Vector(0, Math.min(0, v.getY()), 0));
        return true;
    }

    /** 무적 (모든 피해 무시) */
    public void invulnerable(Player target, int ticks) {
        apply(target, Status.INVULNERABLE, ticks);
    }

    /** 대상 지정 불가 (다른 사람 스킬의 대상이 되지 않음) */
    public void untargetable(Player target, int ticks) {
        apply(target, Status.UNTARGETABLE, ticks);
    }

    /**
     * 상태를 ticks 동안 건다. 이미 걸려 있으면 더 긴 쪽으로 늘린다.
     * 방해 효과는 보호 대상(OP/면역 권한/안전 구역)에게 걸리지 않고 false 를 돌려준다.
     */
    public boolean apply(Player target, Status status, int ticks) {
        if (target == null || ticks <= 0) return false;
        if (status.hostile && targets != null && targets.isProtected(target)) return false;
        EnumMap<Status, Long> m = until.computeIfAbsent(target.getUniqueId(), k -> new EnumMap<>(Status.class));
        long end = now + ticks;
        m.merge(status, end, Math::max);
        return true;
    }

    public boolean has(Player p, Status status) {
        return remainingTicks(p, status) > 0;
    }

    /** 남은 틱 (걸려 있지 않으면 0) */
    public int remainingTicks(Player p, Status status) {
        if (p == null) return 0;
        EnumMap<Status, Long> m = until.get(p.getUniqueId());
        if (m == null) return 0;
        Long end = m.get(status);
        return end == null ? 0 : (int) Math.max(0, end - now);
    }

    /** 상태 하나를 바로 푼다 */
    public void clear(Player p, Status status) {
        EnumMap<Status, Long> m = until.get(p.getUniqueId());
        if (m == null) return;
        m.remove(status);
        if (status == Status.HACKED_SCREEN) p.resetTitle();
    }

    // ===== 해킹 화면 =====

    /**
     * 화면 가운데에 제목/부제목을 ticks 동안 띄운다 (색상 코드 &amp; 사용 가능, 문구는 yml 에서 가져올 것).
     * 보호 대상이면 false.
     */
    public boolean hackedScreen(Player target, String title, String subtitle, int ticks) {
        if (!apply(target, Status.HACKED_SCREEN, ticks)) return false;
        LegacyComponentSerializer s = LegacyComponentSerializer.legacySection();
        Component t = s.deserialize(Messages.color(title == null ? "" : title));
        Component sub = s.deserialize(Messages.color(subtitle == null ? "" : subtitle));
        target.showTitle(Title.title(t, sub, Title.Times.times(Duration.ZERO, Duration.ofMillis(ticks * 50L),
                Duration.ofMillis(250))));
        return true;
    }

    // ===== 조종 =====

    /**
     * controller 가 victim 을 ticks 동안 조종한다. 매 틱 handler.tick(session) 이 불린다.
     * 다음 경우에는 시작하지 않고 false: victim 이 보호 대상이거나 controller 의 정당한 공격 대상이 아님(같은 동아리 등),
     * 조종 면역 시간 중, 이미 조종당하는 중, ticks 가 0 이하.
     */
    public boolean control(Player controller, Player victim, int ticks, ControlHandler handler) {
        if (controller == null || victim == null || handler == null || ticks <= 0) return false;
        if (targets != null && !targets.isHostileTarget(controller, victim)) return false;
        if (isControlImmune(victim) || controls.containsKey(victim.getUniqueId())) return false;
        controls.put(victim.getUniqueId(), new ControlSession(this, controller, victim, handler, ticks));
        return true;
    }

    public boolean isControlled(Player victim) {
        return controls.containsKey(victim.getUniqueId());
    }

    /** victim 의 진행 중인 조종 (없으면 null) */
    public ControlSession controlOf(Player victim) {
        return controls.get(victim.getUniqueId());
    }

    /** 조종을 끝낸다. 피해자는 조종 면역 시간을 얻는다 */
    public void endControl(Player victim) {
        ControlSession s = controls.remove(victim.getUniqueId());
        if (s == null) return;
        controlImmuneUntil.put(victim.getUniqueId(), now + Math.round(MapConfig.controlImmunitySeconds * 20.0));
        if (victim.isOnline()) {
            Vector v = victim.getVelocity();
            victim.setVelocity(new Vector(0, v.getY(), 0));
        }
        s.markEnded();
    }

    public boolean isControlImmune(Player victim) {
        Long end = controlImmuneUntil.get(victim.getUniqueId());
        return end != null && end > now;
    }

    // ===== 임시 게임모드 =====

    /**
     * 게임모드를 ticks 동안 바꾼다 (0 이하면 자동으로 되돌리지 않음 → restoreGameMode 로 직접).
     * 원래 게임모드와 위치는 플레이어 PDC 에 저장되어 서버가 꺼져도 다음 접속 때 되돌아간다.
     */
    public void tempGameMode(Player p, GameMode mode, int ticks) {
        tempGameMode.apply(p, mode);
        BukkitTask old = gameModeTasks.remove(p.getUniqueId());
        if (old != null) old.cancel();
        if (ticks > 0) {
            UUID id = p.getUniqueId();
            gameModeTasks.put(id, Bukkit.getScheduler().runTaskLater(plugin, () -> {
                gameModeTasks.remove(id);
                Player online = Bukkit.getPlayer(id);
                if (online != null) tempGameMode.restore(online, true);
            }, ticks));
        }
    }

    /** 임시 게임모드를 원래대로 (teleportBack 이면 원래 위치로도). @return 되돌릴 것이 있었으면 true */
    public boolean restoreGameMode(Player p, boolean teleportBack) {
        BukkitTask old = gameModeTasks.remove(p.getUniqueId());
        if (old != null) old.cancel();
        return tempGameMode.restore(p, teleportBack);
    }

    public boolean isTempGameMode(Player p) {
        return tempGameMode.isActive(p);
    }

    // ===== 이동 도우미 =====

    /** 지형 안전 규칙을 적용한 속도 (위험하면 수평 성분 0) */
    public Vector safeVelocity(Player p, Vector v) {
        return TerrainSafety.safeVelocity(p.getLocation(), v, MapConfig.controlMaxDrop);
    }

    /** 밀치기/띄우기. 지형 안전 규칙을 적용해 속도를 준다 (대상 확인은 호출한 쪽에서 SkillTargets 로) */
    public void push(Player target, Vector velocity) {
        if (has(target, Status.FREEZE)) velocity = new Vector(0, Math.min(0, velocity.getY()), 0);
        target.setVelocity(safeVelocity(target, velocity));
    }

    // ===== 매 틱 / 정리 =====

    /** SkillService 가 매 틱 부른다 */
    public void tick() {
        now++;
        for (ControlSession s : new ArrayList<>(controls.values())) {
            Player v = s.victim();
            Player c = s.controller();
            // 조종하는 동안에도 대상 규칙(축제 PvP: 학교 안, 경기 끝남 등)을 매 틱 다시 본다
            if (!v.isOnline() || v.isDead() || !c.isOnline() || MapConfig.isSafeZone(v.getLocation())
                    || (targets != null && (targets.isImmune(v) || !targets.isHostileTarget(c, v)))) {
                endControl(v);
                continue;
            }
            try {
                s.tick();
            } catch (RuntimeException e) {
                logError("조종 처리 중 오류", e);
                endControl(v);
                continue;
            }
            if (s.expired() && controls.get(v.getUniqueId()) == s) endControl(v);
        }
        // 끝난 상태 기록 정리 (해킹 화면은 제목이 스스로 사라진다)
        until.values().forEach(m -> m.values().removeIf(end -> end <= now));
        until.values().removeIf(Map::isEmpty);
        controlImmuneUntil.values().removeIf(end -> end <= now);
    }

    /** 플레이어 한 명의 모든 상태를 푼다 */
    public void cleanup(Player p, CleanupReason reason) {
        UUID id = p.getUniqueId();
        endControl(p);
        for (ControlSession s : new ArrayList<>(controls.values())) {
            if (s.controller().getUniqueId().equals(id)) endControl(s.victim());
        }
        if (reason != CleanupReason.WORLD_CHANGE) {
            EnumMap<Status, Long> m = until.remove(id);
            if (m != null && m.containsKey(Status.HACKED_SCREEN) && p.isOnline()) p.resetTitle();
        }
        restoreGameMode(p, reason.teleportsBack());
        if (reason == CleanupReason.QUIT) controlImmuneUntil.remove(id);
    }

    /** 플러그인 종료/설정리로드: 접속자 정리는 SkillService 가 한 뒤 남은 기록을 모두 지운다 */
    public void cleanupAll() {
        for (ControlSession s : new ArrayList<>(controls.values())) endControl(s.victim());
        controls.clear();
        until.clear();
        controlImmuneUntil.clear();
        for (BukkitTask t : gameModeTasks.values()) t.cancel();
        gameModeTasks.clear();
    }

    /** 접속할 때: 서버가 꺼져 되돌리지 못한 임시 게임모드를 되돌린다 */
    public void onJoin(Player p) {
        tempGameMode.restore(p, true);
    }

    public void logError(String what, Throwable e) {
        plugin.getLogger().log(Level.WARNING, "[스킬] " + what + ": " + e, e);
    }

    /** 현재 진행 중인 조종 목록 (복사본) */
    public List<ControlSession> activeControls() {
        return new ArrayList<>(controls.values());
    }
}
