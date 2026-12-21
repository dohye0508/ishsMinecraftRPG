package kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillService;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.util.BoundingBox;

/**
 * RAIBIT 전용 이벤트 처리.
 * <ul>
 *   <li>조종당하는 사람의 이동 입력 바꾸기 (입력 해킹: 반대로, 원격 조종: 본인 입력 없앰, 봇넷: 시전자 곁을 못 떠남)</li>
 *   <li>RAIBIT 의 근접 공격으로 백도어 심기</li>
 * </ul>
 * 바뀐 이동도 지형 안전 규칙(용암/불/공허/높은 낙차 쪽 금지)과 블록 충돌을 확인하고, 위험하면 수평 이동을 없앤다.
 */
public final class RaibitListener implements Listener {

    private final String clubId;
    private final String backdoorType;

    public RaibitListener(String clubId, String backdoorType) {
        this.clubId = clubId;
        this.backdoorType = backdoorType;
    }

    // ===== 조종 중 이동 =====

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        RaibitState.Steer s = RaibitState.STEERS.get(p.getUniqueId());
        if (s == null) return;
        if (s.session == null || s.session.isEnded()) {
            RaibitState.removeSteer(p, s);
            return;
        }
        Location from = event.getFrom();
        Location to = event.getTo();
        double dx = to.getX() - from.getX();
        double dz = to.getZ() - from.getZ();
        if (Math.abs(dx) < 1e-6 && Math.abs(dz) < 1e-6) return; // 회전/위아래만

        double nx;
        double nz;
        switch (s.mode) {
            case REVERSE -> {
                nx = -dx;
                nz = -dz;
            }
            case STEER -> {
                if (s.desired == null) {
                    nx = 0;
                    nz = 0;
                } else {
                    double[] c = RaibitMath.clampAlong(dx, dz, s.desired[0], s.desired[1], s.maxStep);
                    nx = c[0];
                    nz = c[1];
                }
            }
            case LEASH -> {
                Player c = Bukkit.getPlayer(s.controller);
                if (c == null || !c.getWorld().equals(p.getWorld())) return;
                Location cl = c.getLocation();
                if (!RaibitMath.leashBlocks(from.distance(cl), to.distance(cl), s.leash)) return;
                nx = 0;
                nz = 0;
            }
            default -> {
                return;
            }
        }
        if (nx == dx && nz == dz) return;
        Location fixed = to.clone();
        if (nx != 0 || nz != 0) {
            if (!safeShift(p, from, nx, to.getY() - from.getY(), nz)) {
                nx = 0;
                nz = 0;
            }
        }
        fixed.setX(from.getX() + nx);
        fixed.setZ(from.getZ() + nz);
        event.setTo(fixed);
    }

    /** from 에서 (nx, dy, nz) 만큼 옮겨도 블록에 끼지 않고 위험한 쪽이 아닌지 */
    private static boolean safeShift(Player p, Location from, double nx, double dy, double nz) {
        World w = from.getWorld();
        if (w == null) return false;
        if (!TerrainSafety.isSafeMove(TerrainSafety.worldProbe(w), from.getX(), from.getY(), from.getZ(), nx, nz,
                w.getMinHeight(), MapConfig.controlMaxDrop)) return false;
        BoundingBox box = p.getBoundingBox().clone().shift(nx, dy, nz).expand(-0.01);
        return !w.hasCollisionsIn(box);
    }

    // ===== 조종 공격: 정한 대상 말고는 맞지 않게 =====

    /** 원격 조종/봇넷의 강제 공격에서 칼 휩쓸기 등으로 다른 플레이어(시전자, 아군)나 몹이 맞는 피해를 없앤다 */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onForcedStrayHit(EntityDamageByEntityEvent event) {
        if (RaibitState.isStrayForcedHit(event.getDamager().getUniqueId(), event.getEntity().getUniqueId())) {
            event.setCancelled(true);
        }
    }

    // ===== 백도어 심기 =====

    /**
     * PvP 규칙(RpgListener, NORMAL, 먼저 등록됨)이 취소하지 않은 근접 공격에만 심는다.
     * StatListener(HIGH)가 커스텀 HP 처리 뒤 모든 플레이어 피해를 취소하므로 MONITOR + ignoreCancelled 로는 절대 불리지 않는다.
     */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onMelee(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker) || !(event.getEntity() instanceof Player victim)) return;
        EntityDamageEvent.DamageCause cause = event.getCause();
        if (cause != EntityDamageEvent.DamageCause.ENTITY_ATTACK && cause != EntityDamageEvent.DamageCause.ENTITY_SWEEP_ATTACK) return;
        PlayerData pd = PlayerManager.getInstance().getPlayerData(attacker.getUniqueId());
        if (pd == null || !clubId.equals(pd.getClub())) return;
        ClubSkillFile file = SkillConfig.club(clubId);
        if (file == null) return;
        SkillDef def = null;
        for (SkillDef d : file.skills.values()) {
            if (backdoorType.equalsIgnoreCase(d.type)) {
                def = d;
                break;
            }
        }
        if (def == null || pd.getLevel() < def.unlockLevel) return;
        SkillService service = SkillService.get();
        if (service == null || !service.targets().isHostileTarget(attacker, victim)) return;

        double seconds = def.params.getDouble("mark-seconds", 60);
        RaibitState.BACKDOORS.put(attacker.getUniqueId(),
                new RaibitState.Backdoor(victim.getUniqueId(), System.currentTimeMillis() + Math.round(seconds * 1000.0)));
        service.actionBar(attacker,
                file.message("backdoor-planted", "target", victim.getName(), "seconds", SkillService.format(seconds)));
    }
}
