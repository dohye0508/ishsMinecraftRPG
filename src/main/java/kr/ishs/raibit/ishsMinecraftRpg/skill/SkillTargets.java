package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.Status;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.StatusService;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * 스킬 대상 찾기. 스킬은 플레이어에게만 적용된다 (몹은 대상이 아니다).
 *
 * <p>공격/방해 스킬의 정당한 대상({@link #isHostileTarget})은 모두 만족해야 한다:</p>
 * <ul>
 *   <li>시전자 본인이 아니고, 접속 중이고, 살아 있고, 같은 월드에 있다</li>
 *   <li>관전/크리에이티브 모드가 아니다</li>
 *   <li>OP 나 ishsrpg.skill.immune 권한자가 아니다 (진행 중인 경기에 선수로 뛰는 동안에는 예외 없이 대상이 된다)</li>
 *   <li>안전 구역(인증 대기소 포함) 안에 있지 않다</li>
 *   <li>대상 지정 불가(UNTARGETABLE) 상태가 아니다</li>
 *   <li>시전자와 같은 동아리가 아니다 (아군 피해 없음). gameplay.yml 의 rules.pvp.require-club 이 켜져 있으면 동아리가 있어야 한다</li>
 *   <li>축제 월드(학교 맵, 야생)에서는 축제 PvP 규칙도 지킨다: 둘 다 진행 중인 경기의 참가자(탈락 안 함)이고,
 *       누구도 학교 안에 있지 않고, 다른 동아리여야 한다 ({@link FestivalGame#canHarm})</li>
 * </ul>
 */
public final class SkillTargets {

    /** 이 권한이 있으면 어떤 방해/공격 스킬의 대상도 되지 않는다 (plugin.yml 기본값: OP) */
    public static final String IMMUNE_PERMISSION = "ishsrpg.skill.immune";

    private final StatusService status;
    private Supplier<FestivalGame> festival = () -> null;

    public SkillTargets(StatusService status) {
        this.status = status;
    }

    /** 축제 규칙을 함께 확인한다 (플러그인이 켜질 때 SkillService 가 연결) */
    void setFestival(Supplier<FestivalGame> festival) {
        this.festival = festival == null ? () -> null : festival;
    }

    /** OP 이거나 면역 권한이 있는지. 진행 중인 경기의 선수는 권한이 있어도 면역이 아니다 (운영진이 선수로 뛰면 똑같이 맞는다) */
    public boolean isImmune(Player p) {
        FestivalGame f = festival.get();
        return immune(p.isOp() || p.hasPermission(IMMUNE_PERMISSION), f != null && f.playing(p));
    }

    static boolean immune(boolean staff, boolean inMatch) {
        return staff && !inMatch;
    }

    /** 면역이거나 안전 구역 안에 있는지 (방해 효과를 걸 수 없는 상태) */
    public boolean isProtected(Player p) {
        return isImmune(p) || MapConfig.isSafeZone(p.getLocation());
    }

    /** 같은 동아리인지 (둘 다 동아리가 있을 때만 true) */
    public static boolean sameClub(Player a, Player b) {
        PlayerData da = PlayerManager.getInstance().getPlayerData(a.getUniqueId());
        PlayerData db = PlayerManager.getInstance().getPlayerData(b.getUniqueId());
        return da != null && db != null && da.hasClub() && db.hasClub() && da.getClub().equals(db.getClub());
    }

    // ===== 해킹(편 바꾸기) =====

    /** 해킹당한 사람 -> (해킹한 사람, 끝나는 시각). RAIBIT 백도어가 건다 */
    private record Hijack(UUID hijacker, long untilMillis) {}

    private final Map<UUID, Hijack> hijacks = new ConcurrentHashMap<>();

    /**
     * victim 의 편을 durationMs 동안 hijacker 쪽으로 바꾼다.
     * 그동안 victim 의 스킬과 공격은 hijacker 의 적(victim 자기 동아리원 포함)을 노리고, hijacker 와 그 동아리원은 건드리지 않는다.
     */
    public void hijack(Player victim, Player hijacker, long durationMs) {
        if (victim == null || hijacker == null || durationMs <= 0) return;
        hijacks.put(victim.getUniqueId(), new Hijack(hijacker.getUniqueId(), System.currentTimeMillis() + durationMs));
    }

    /** victim 을 해킹 중인 접속한 플레이어 (없거나 끝났으면 null) */
    public Player hijackerOf(Player victim) {
        if (victim == null) return null;
        Hijack h = hijacks.get(victim.getUniqueId());
        if (h == null) return null;
        Player hijacker = h.untilMillis() > System.currentTimeMillis() ? Bukkit.getPlayer(h.hijacker()) : null;
        if (hijacker == null || !hijacker.isOnline()) {
            hijacks.remove(victim.getUniqueId(), h);
            return null;
        }
        return hijacker;
    }

    /** p 가 걸었거나 당한 해킹을 모두 푼다 (나가기, 죽음, 리로드) */
    public void clearHijacks(Player p) {
        UUID id = p.getUniqueId();
        hijacks.remove(id);
        hijacks.values().removeIf(h -> h.hijacker().equals(id));
    }

    public void clearAllHijacks() {
        hijacks.clear();
    }

    /** caster 의 공격/방해 스킬이 target 에게 닿아도 되는지 (위 규칙 전부) */
    public boolean isHostileTarget(Player caster, Player target) {
        if (caster == null || target == null || caster.equals(target)) return false;
        // 해킹당한 사람은 해킹한 사람의 편에서 판단한다: 해킹한 사람과 그 동아리원은 대상이 아니고, 자기 동아리원은 대상이 된다
        Player hijacker = hijackerOf(caster);
        if (hijacker != null) {
            if (target.equals(hijacker)) return false;
            caster = hijacker;
        }
        if (!target.isOnline() || target.isDead() || !target.isValid()) return false;
        if (target.getGameMode() == GameMode.SPECTATOR || target.getGameMode() == GameMode.CREATIVE) return false;
        if (!target.getWorld().equals(caster.getWorld())) return false;
        if (isProtected(target)) return false;
        if (status.has(target, Status.UNTARGETABLE)) return false;
        PlayerData dt = PlayerManager.getInstance().getPlayerData(target.getUniqueId());
        if (dt == null) return false;
        if (GameplayConfig.pvpRequireClub && !dt.hasClub()) return false;
        if (sameClub(caster, target)) return false;
        // 축제 PvP 보호: 학교 안, 경기 밖(대기/끝남), 탈락한 사람, 비참가자에게는 스킬도 통하지 않는다
        FestivalGame f = festival.get();
        return f == null || !f.field(target.getWorld()) || f.canHarm(caster, target);
    }

    /** target 이 caster 의 아군(같은 동아리, 관전 모드 아님, 살아 있음)인지. 본인은 포함하지 않는다 */
    public boolean isAlly(Player caster, Player target) {
        if (caster == null || target == null || caster.equals(target)) return false;
        if (!target.isOnline() || target.isDead() || target.getGameMode() == GameMode.SPECTATOR) return false;
        if (!target.getWorld().equals(caster.getWorld())) return false;
        Player hijacker = hijackerOf(caster);
        if (hijacker != null) return target.equals(hijacker) || sameClub(hijacker, target);
        return sameClub(caster, target);
    }

    /**
     * eye 위치에서 direction 방향으로 range 블록 안의 첫 번째 정당한 대상 (블록에 막히면 null).
     * 정당하지 않은 플레이어(아군 등)는 통과해서 그 뒤를 본다.
     */
    public Player crosshair(Player caster, Location eye, Vector direction, double range) {
        World w = eye.getWorld();
        if (w == null || range <= 0 || direction.lengthSquared() < 1e-9) return null;
        RayTraceResult r = w.rayTrace(eye, direction.clone().normalize(), range, FluidCollisionMode.NEVER, true, 0.3,
                e -> e instanceof Player t && isHostileTarget(caster, t));
        if (r == null || !(r.getHitEntity() instanceof Player hit)) return null;
        return hit;
    }

    /** center 에서 radius 블록(구) 안의 정당한 대상들, 가까운 순 */
    public List<Player> hostilesInRadius(Player caster, Location center, double radius) {
        List<Player> out = new ArrayList<>();
        if (center.getWorld() == null) return out;
        double r2 = radius * radius;
        for (Player p : center.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(center) <= r2 && isHostileTarget(caster, p)) out.add(p);
        }
        out.sort(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(center)));
        return out;
    }

    /** center 에서 radius 블록 안의 아군들, 가까운 순. includeSelf 면 시전자도 (범위 안이면) 넣는다 */
    public List<Player> alliesInRadius(Player caster, Location center, double radius, boolean includeSelf) {
        List<Player> out = new ArrayList<>();
        if (center.getWorld() == null) return out;
        double r2 = radius * radius;
        for (Player p : center.getWorld().getPlayers()) {
            if (p.getLocation().distanceSquared(center) > r2) continue;
            if ((includeSelf && p.equals(caster)) || isAlly(caster, p)) out.add(p);
        }
        out.sort(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(center)));
        return out;
    }

    /** center 에서 radius 안의 가장 가까운 정당한 대상 (없으면 null) */
    public Player nearestHostile(Player caster, Location center, double radius) {
        List<Player> list = hostilesInRadius(caster, center, radius);
        return list.isEmpty() ? null : list.get(0);
    }
}
