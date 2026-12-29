package kr.ishs.raibit.ishsMinecraftRpg.listener;

import io.papermc.paper.entity.TeleportFlag;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthManager;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalMatch;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalSettings;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleMoveEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 직사각형 맵 경계.
 * 바닐라 월드보더는 정사각형만 가능해서 다음 두 가지로 직사각형처럼 동작시킨다.
 * <ul>
 *   <li>이동 제한: 도보 이동·탈것 이동·텔레포트 이벤트로 직사각형 밖으로 못 나가게 막는다.</li>
 *   <li>시각 표시: 플레이어마다 가상 월드보더(Player#setWorldBorder)를 보내서,
 *       가까운 경계 변에 바닐라 월드보더의 파란 벽이 정확히 겹쳐 보이게 한다.</li>
 * </ul>
 *
 * 경계 범위와 사용 여부는 config.yml(border 항목)에서 읽는다. (MapConfig 참고)
 * 인증 중인 플레이어는 인증 대기소(경계 밖)에 있으므로 여기서 제외하고,
 * 인증 대기소 이동 제한은 AuthListener가 처리한다.
 */
public class MapBorderListener implements Listener {

    /** 경계 밖으로 나가려 할 때 안쪽으로 밀어 넣는 여유 거리 */
    private static final double MARGIN = 0.3;

    /**
     * 가상 월드보더의 한 변 길이.
     * 가까운 변만 실제 경계에 맞추고, 나머지 변은 이 크기만큼 멀리 떨어뜨려 보이지 않게 한다.
     */
    private static final double VIRTUAL_BORDER_SIZE = 100000.0;

    /** 갱신 주기 (틱, 10틱 = 0.5초) */
    private static final long VISUAL_PERIOD_TICKS = 10L;

    private final AuthManager authManager;

    /** UUID → 마지막으로 보낸 가상 보더 종류 (같은 값이면 패킷을 다시 보내지 않는다) */
    private final Map<UUID, Integer> lastBorderKey = new ConcurrentHashMap<>();
    private final WorldBorder[] cachedBorders = new WorldBorder[8];

    private final FestivalGame festival;

    public MapBorderListener(AuthManager authManager, FestivalGame festival) {
        this.festival = festival;
        this.authManager = authManager;
    }

    /** 플레이어별 가상 월드보더를 계속 맞춰 주는 반복 작업을 시작한다 */
    public void startVisualTask(Plugin plugin) {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                updateVirtualBorder(player);
            }
        }, VISUAL_PERIOD_TICKS, VISUAL_PERIOD_TICKS);
    }

    /** config.yml을 다시 불러온 뒤 호출: 이미 보낸 가상 보더를 지우고 다음 갱신 때 새 값으로 다시 보낸다 */
    public void refresh() {
        for (int i = 0; i < cachedBorders.length; i++) cachedBorders[i] = null;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (lastBorderKey.remove(player.getUniqueId()) != null) {
                player.setWorldBorder(null);
            }
        }
    }

    private boolean festivalBorder() { return festival.match.phase() != FestivalMatch.Phase.WAITING; }
    private double minX() { return festivalBorder() ? festival.settings().arena.minX() : MapConfig.borderMinX; }
    private double minZ() { return festivalBorder() ? festival.settings().arena.minZ() : MapConfig.borderMinZ; }
    private double maxX() { return festivalBorder() ? festival.settings().arena.maxX() + 1 : MapConfig.borderMaxX; }
    private double maxZ() { return festivalBorder() ? festival.settings().arena.maxZ() + 1 : MapConfig.borderMaxZ; }

    /** Both ends of the block range shown to staff are inclusive. */
    public FestivalSettings.Area activeArea() {
        return new FestivalSettings.Area((int) minX(), (int) minZ(), (int) maxX() - 1, (int) maxZ() - 1);
    }

    /** Returns whether the location is inside the active rectangular border (or outside the main world). */
    public boolean isInsideBorder(Location loc) {
        if (loc == null || loc.getWorld() == null) return false;
        return !FestivalGame.isMain(loc.getWorld()) || isInside(loc.getX(), loc.getZ());
    }

    private boolean isInside(double x, double z) {
        return x >= minX() && x < maxX() && z >= minZ() && z < maxZ();
    }

    private boolean isBorderAdmin(Player player) {
        return player.isOp()
                || player.hasPermission("ishsrpg.border.admin")
                || player.hasPermission("ishsrpg.festival.admin");
    }

    private Location clampLocation(Location loc) {
        double minX = minX(), maxX = maxX();
        double minZ = minZ(), maxZ = maxZ();
        double loX = minX + MARGIN, hiX = maxX - MARGIN;
        double loZ = minZ + MARGIN, hiZ = maxZ - MARGIN;
        Location clamped = loc.clone();
        clamped.setX(loX <= hiX ? Math.min(Math.max(loc.getX(), loX), hiX) : (minX + maxX) / 2.0);
        clamped.setZ(loZ <= hiZ ? Math.min(Math.max(loc.getZ(), loZ), hiZ) : (minZ + maxZ) / 2.0);
        return clamped;
    }

    private void clampVehicle(Entity vehicle, Location to) {
        Location clamped = clampLocation(to);
        vehicle.setVelocity(new Vector());
        if (vehicle.teleport(clamped, TeleportFlag.EntityState.RETAIN_PASSENGERS)) {
            return;
        }
        List<Entity> passengers = List.copyOf(vehicle.getPassengers());
        vehicle.eject();
        vehicle.teleport(clamped);
        for (Entity passenger : passengers) {
            passenger.teleport(clamped);
        }
    }

    private void updateVirtualBorder(Player player) {
        UUID uuid = player.getUniqueId();
        World world = player.getWorld();

        // 경계를 끄는 설정이거나, 오버월드가 아니거나, 인증 중이면 가상 보더를 쓰지 않는다
        if (!MapConfig.borderEnabled
                || !FestivalGame.isMain(world)
                || !authManager.isAuthenticated(player)) {
            if (lastBorderKey.remove(uuid) != null) {
                player.setWorldBorder(null);
            }
            return;
        }

        Location loc = player.getLocation();
        // 가까운 쪽 변을 고른다 (서쪽/동쪽, 북쪽/남쪽)
        boolean nearWest = (loc.getX() - minX()) <= (maxX() - loc.getX());
        boolean nearNorth = (loc.getZ() - minZ()) <= (maxZ() - loc.getZ());
        int key = (nearWest ? 1 : 0) | (nearNorth ? 2 : 0) | (festivalBorder() ? 4 : 0);

        Integer last = lastBorderKey.get(uuid);
        if (last != null && last == key) return;

        WorldBorder border = cachedBorders[key];
        if (border == null) {
            // 가까운 변이 정확히 실제 경계에 오도록 정사각형을 배치한다
            double squareMinX = nearWest ? minX() : maxX() - VIRTUAL_BORDER_SIZE;
            double squareMinZ = nearNorth ? minZ() : maxZ() - VIRTUAL_BORDER_SIZE;

            border = Bukkit.createWorldBorder();
            border.setCenter(squareMinX + VIRTUAL_BORDER_SIZE / 2.0, squareMinZ + VIRTUAL_BORDER_SIZE / 2.0);
            border.setSize(VIRTUAL_BORDER_SIZE);
            border.setDamageAmount(0.0);
            border.setDamageBuffer(0.0);
            border.setWarningDistance(0);
            border.setWarningTime(0);
            cachedBorders[key] = border;
        }

        player.setWorldBorder(border);
        lastBorderKey.put(uuid, key);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        lastBorderKey.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!MapConfig.borderEnabled) return;

        Player player = event.getPlayer();
        Location to = event.getTo();
        if (to == null) return;

        World world = to.getWorld();
        if (world == null || !FestivalGame.isMain(world)) return;

        // 인증 중인 플레이어는 인증 대기소(경계 밖)에 있으므로 제외
        if (!authManager.isAuthenticated(player)) return;

        // X/Z 블록 위치 변경 없으면 무시 (머리 회전·수직 점프)
        Location from = event.getFrom();
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockZ() == to.getBlockZ()) return;

        if (isInside(to.getX(), to.getZ())) return; // 경계 안

        if (player.isInsideVehicle() && player.getVehicle() != null) {
            if (!isBorderAdmin(player)) {
                clampVehicle(player.getVehicle(), to);
            }
            return;
        }

        // 경계 밖이면 가장 가까운 경계 안쪽으로 되돌림
        event.setTo(clampLocation(to));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onVehicleMove(VehicleMoveEvent event) {
        if (!MapConfig.borderEnabled) return;

        Location to = event.getTo();
        if (to == null || to.getWorld() == null || !FestivalGame.isMain(to.getWorld())) return;
        if (isInside(to.getX(), to.getZ())) return;

        Entity vehicle = event.getVehicle();
        boolean hasRestrictedRider = false;
        for (Entity passenger : vehicle.getPassengers()) {
            if (passenger instanceof Player p && authManager.isAuthenticated(p) && !isBorderAdmin(p)) {
                hasRestrictedRider = true;
                break;
            }
        }
        if (hasRestrictedRider) {
            clampVehicle(vehicle, to);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        if (!MapConfig.borderEnabled) return;

        Player player = event.getPlayer();
        Location to = event.getTo();
        if (to == null || to.getWorld() == null || !FestivalGame.isMain(to.getWorld())) return;
        if (!authManager.isAuthenticated(player) || isBorderAdmin(player)) return;
        if (MapConfig.isInAuthArea(to.getX(), to.getZ())) return;
        if (isInside(to.getX(), to.getZ())) return;

        PlayerTeleportEvent.TeleportCause cause = event.getCause();
        if (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                || cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT
                || cause == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) {
            event.setCancelled(true);
            return;
        }
        event.setTo(clampLocation(to));
    }
}
