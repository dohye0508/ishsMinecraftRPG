package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.GameMode;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

/** 중계 계정에만 보이는 빈 디스플레이를 따라가며 클라이언트가 두 틱 사이의 움직임을 보간한다. */
final class BroadcastCamera {
    private final Plugin plugin;
    private final Player viewer;
    private ItemDisplay lens;
    private double bearing;
    private long start;

    BroadcastCamera(Plugin plugin, Player viewer) {
        this.plugin = plugin;
        this.viewer = viewer;
    }

    void cut() {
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

    // 선수의 시선이 급히 돌아가도 카메라는 한 번에 최대 8도만 회전한다.
    static double turn(double angle, double goal) {
        double delta = Math.IEEEremainder(goal - angle, 2 * Math.PI);
        return angle + Math.clamp(delta * .18, -.14, .14);
    }

    private static Vector offset(double angle, double distance, double height) {
        return new Vector(Math.sin(angle) * distance, height, -Math.cos(angle) * distance);
    }

    boolean follow(Player player, Location other, long now) {
        Location focus = player.getLocation().add(0, 1.15, 0);
        double goal = Math.toRadians(focus.getYaw());
        double t = lens == null ? 0 : (now - start) / 1000.0;
        double distance = 5.8 - 1.6 * Math.min(1, t / 8);
        double height = 2.3;
        if (other != null) {
            if (other.getWorld() != focus.getWorld() || other.distanceSquared(focus) > 24 * 24) return false;
            Vector line = other.toVector().subtract(focus.toVector());
            focus.add(line.clone().multiply(.5));
            // 교전 축의 같은 쪽에 머물러 두 선수가 자리를 바꿔도 화면이 뒤집히지 않게 한다.
            goal = Math.atan2(line.getZ(), line.getX());
            if (lens != null && Math.cos(goal - bearing) < 0) goal += Math.PI;
            distance = Math.max(4.8, line.length() * 1.1 + 2);
            height = distance * .55;
        }
        bearing = lens == null ? goal : turn(bearing, goal);
        double arc = other == null ? .52 * Math.cos(t * .36) : .30 * Math.sin(t * .65);
        Vector arm = offset(bearing + arc, distance, height);
        var hit = focus.getWorld().rayTraceBlocks(focus, arm, arm.length(), FluidCollisionMode.NEVER, true);
        if (hit != null) {
            double clear = hit.getHitPosition().distance(focus.toVector()) - .45;
            if (clear < 2 || other != null) return false;
            arm.normalize().multiply(clear);
        }
        return move(focus, arm, now);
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
                d.setTeleportDuration(3);
            });
            viewer.showEntity(plugin, lens);
        } else if (!lens.teleport(at)) return false;
        if (lens.isTrackedBy(viewer) && !lens.equals(viewer.getSpectatorTarget()))
            viewer.setSpectatorTarget(lens);
        return true;
    }
}
