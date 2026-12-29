package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.GameMode;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

/** 중계 계정에만 보이는 빈 디스플레이를 따라가며 클라이언트가 틱 사이의 움직임을 보간한다. */
final class BroadcastCamera {
    private final Plugin plugin;
    private final Player viewer;
    private ItemDisplay lens;
    private Location aim;
    private double bearing;
    private double reach;
    private boolean opponentLeft = true;
    private long start;

    BroadcastCamera(Plugin plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
    }

    boolean opponentLeft() {
        return opponentLeft;
    }

    void cut() {
        aim = null;
        opponentLeft = true;
        if (lens == null) return;
        if (viewer.isOnline() && viewer.getGameMode() == GameMode.SPECTATOR
                && lens.equals(viewer.getSpectatorTarget())) viewer.setSpectatorTarget(null);
        lens.remove();
        lens = null;
    }

    // 경기 전에는 학교 정면을 가로지르고, 정복과 우승 장면에서는 섬 둘레를 돈다.
    void orbit(Location center, boolean school, long now) {
        double t = lens == null ? 0 : (now - start) / 1000.0;
        double angle = school ? 2.56 + .45 * Math.sin(t / 8) : Math.PI / 4 + t * .115;
        double distance = school ? 55 + 6 * Math.cos(t / 7) : 19 + 4 * Math.cos(t / 4);
        double height = school ? 32 + 4 * Math.cos(t / 7) : 11 + 3 * Math.cos(t / 4);
        move(center, offset(angle, distance, height), now);
    }

    // 선수의 시선이 급히 돌아가도 카메라는 한 틱에 최대 3도만 회전한다.
    static double turn(double angle, double goal) {
        double delta = Math.IEEEremainder(goal - angle, 2 * Math.PI);
        return angle + Math.clamp(delta * .09, -.052, .052);
    }

    private static Vector offset(double angle, double distance, double height) {
        return new Vector(Math.sin(angle) * distance, height, -Math.cos(angle) * distance);
    }

    boolean follow(Player player, Location other, long now, boolean splitBase) {
        Location focus = player.getLocation().add(0, 1.15, 0);
        if (aim != null && (aim.getWorld() != focus.getWorld() || aim.distanceSquared(focus) > 12 * 12)) cut();
        double goal = Math.toRadians(focus.getYaw());
        double t = lens == null ? 0 : (now - start) / 1000.0;
        double distance = 5 + .8 * Math.cos(Math.PI * Math.min(1, t / 8));
        if (other != null) {
            if (other.getWorld() != focus.getWorld() || other.distanceSquared(focus) > 24 * 24) return false;
            Vector line = other.toVector().subtract(focus.toVector());
            focus.add(line.clone().multiply(.5));
            // 교전 축의 같은 쪽에 머물러 두 선수가 자리를 바꿔도 화면이 뒤집히지 않게 한다.
            goal = Math.atan2(line.getZ(), line.getX());
            // 기본 구도에서는 상대가 왼쪽이다. 두 선수가 교차하면 자막 순서도 뒤집는다.
            opponentLeft = lens == null || Math.cos(goal - bearing) >= 0;
            if (!opponentLeft) goal += Math.PI;
            distance = Math.max(4.8, line.length() * 1.1 + 2);
            // 분할 화면은 중앙 절반만 사용하므로 신호기 위 체력바까지 들어오게 물러난다.
            if (splitBase) distance = Math.max(9.5, distance * 1.4);
        }
        // 점프와 계단에서는 높이를 더 천천히 따라간다. 새 장면은 이전 좌표에서 이어 붙이지 않는다.
        if (aim == null) aim = focus.clone();
        else aim.add((focus.getX() - aim.getX()) * .28, (focus.getY() - aim.getY()) * .14,
                (focus.getZ() - aim.getZ()) * .28);
        bearing = lens == null ? goal : turn(bearing, goal);
        double arc = other == null ? .52 * Math.cos(t * .36) : .30 * Math.sin(t * .65);
        // 벽이 다가오면 즉시 당기고, 벽을 지나면 천천히 원래 거리로 돌아간다.
        reach = lens == null ? distance : reach + (distance - reach) * .16;
        Vector arm = offset(bearing + arc, reach, other == null ? 2.3 : reach * .55);
        Vector path = aim.toVector().add(arm).subtract(focus.toVector());
        if (path.lengthSquared() < 4) return false;
        var hit = focus.getWorld().rayTraceBlocks(focus, path, path.length(), FluidCollisionMode.NEVER, true);
        if (hit != null) {
            double clear = hit.getHitPosition().distance(focus.toVector()) - .45;
            if (clear < 2 || other != null) return false;
            arm = path.normalize().multiply(clear);
            reach = Math.hypot(arm.getX(), arm.getZ());
            return move(focus, arm, now);
        }
        return move(aim, arm, now);
    }

    private boolean move(Location focus, Vector arm, long now) {
        Location at = focus.clone().add(arm).setDirection(arm.clone().multiply(-1));
        if (lens != null && (!lens.isValid() || lens.getWorld() != at.getWorld()
                || lens.getLocation().distanceSquared(at) > 12 * 12)) cut();
        if (lens == null) {
            if (viewer.getSpectatorTarget() != null) viewer.setSpectatorTarget(null);
            if (viewer.getWorld() != at.getWorld() || viewer.getLocation().distanceSquared(at) > 32 * 32) {
                if (!viewer.teleport(at.clone().subtract(0, viewer.getEyeHeight(), 0))) return false;
            }
            start = now;
            lens = at.getWorld().spawn(at, ItemDisplay.class, d -> {
                d.setVisibleByDefault(false);
                d.setPersistent(false);
                d.setGravity(false);
                // 파노라마는 느린 회전을 길게 보간하고 선수 추적은 이동 지연을 줄인다.
                d.setTeleportDuration(aim == null ? 6 : 3);
            });
            viewer.showEntity(plugin, lens);
        } else if (!lens.teleport(at)) return false;
        if (lens.isTrackedBy(viewer) && !lens.equals(viewer.getSpectatorTarget()))
            viewer.setSpectatorTarget(lens);
        return true;
    }
}
