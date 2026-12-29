package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.plan.QuestDestination;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/**
 * 받은 의뢰의 NPC 쪽을 가리키는 빛 점선. 보는 사람에게만 보이고, 눈앞에서 시작해 NPC 쪽으로 휘어 나간다.
 * 벽이나 계단을 돌아가는 길은 찾지 않는다. NPC가 위층에 있으면 점들이 올라가고, 아래층에 있으면 내려간다.
 */
public final class QuestTrail {
    private static final long PERIOD = 8L;
    private static final Color LIGHT = Color.fromRGB(0x22, 0xC8, 0xFF); // 지도의 목적지 표시와 같은 하늘색

    static final int DOTS = 9;
    /** 첫 점까지의 거리와 점 사이 간격. 모두 합쳐 앞으로 8칸쯤이다 */
    static final double FRONT = 1.5, GAP = 0.8;
    /** NPC에게 이만큼 가까워지면 보여 주지 않는다 */
    static final double NEAR = 3;
    /** 지도의 "위쪽", "아래쪽" 안내와 같은 높이 차이 */
    private static final double FLOOR = 4;
    /** 층이 다를 때 첫 점부터 마지막 점까지 오르내리는 높이 */
    private static final double CLIMB = 2;
    /** 점 하나마다 꺾을 수 있는 가장 큰 각도. 뒤쪽 목적지도 눈앞에서 돌아가는 곡선으로 보인다 */
    private static final double TURN = Math.toRadians(40);

    private final FestivalGame game;

    public QuestTrail(FestivalGame game) {
        this.game = game;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(game.plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) show(p);
        }, PERIOD, PERIOD);
    }

    private void show(Player p) {
        World world = p.getWorld();
        if (!FestivalGame.isMain(world) || p.isDead() || p.getGameMode() == GameMode.SPECTATOR || !game.auth(p)
                || game.plugin.pictureGuide().showing(p)) return;
        QuestDestination to = game.quests.destination(p);
        if (to == null) return;
        Location at = p.getLocation(), eye = p.getEyeLocation();
        Vector target = new Vector(to.x(), to.y(), to.z());
        if (arrived(at.toVector(), target)) return;

        double angle = Math.toRadians(at.getYaw() + 90);
        RayTraceResult wall = hit(eye, new Vector(Math.cos(angle), 0, Math.sin(angle)), FRONT);
        double front = wall == null ? FRONT
                : Math.max(0.35, wall.getHitPosition().distance(eye.toVector()) - 0.25);
        List<Vector> dots = path(at.toVector(), p.getEyeHeight(), at.getYaw(), target, front, dot -> {
            Vector way = dot.clone().subtract(eye.toVector());
            return hit(eye, way, way.length()) == null;
        });
        for (int i = 0; i < dots.size(); i++) {
            Vector dot = dots.get(i);
            // 점마다 다음 점의 자리까지 흘러가므로, 선 전체가 NPC 쪽으로 흐르는 것처럼 보인다
            Vector next = i + 1 < dots.size() ? dots.get(i + 1)
                    : i > 0 ? dot.clone().multiply(2).subtract(dots.get(i - 1)) : dot;
            p.spawnParticle(Particle.TRAIL, dot.getX(), dot.getY(), dot.getZ(), 1, 0, 0, 0, 0,
                    new Particle.Trail(next.toLocation(world), LIGHT, (int) PERIOD + 1), true);
        }
    }

    private static RayTraceResult hit(Location eye, Vector way, double distance) {
        if (distance < 1e-3) return null;
        return eye.getWorld().rayTraceBlocks(eye, way, distance, FluidCollisionMode.NEVER, true);
    }

    static boolean arrived(Vector feet, Vector target) {
        return feet.distanceSquared(target) <= NEAR * NEAR;
    }

    /** 벽이 가까우면 점 간격을 좁혀, 적어도 앞쪽 세 점은 벽 앞에 보이게 한다. */
    static List<Vector> path(Vector feet, double eyeHeight, double yaw, Vector target, double front, Predicate<Vector> seen) {
        List<Vector> dots = List.of();
        for (double gap = GAP; gap >= GAP / 4; gap /= 2) {
            dots = path(feet, eyeHeight, yaw, target, front, gap);
            if (dots.size() < 3 || seen.test(dots.get(2))) break;
        }
        return dots;
    }

    private static List<Vector> path(Vector feet, double eyeHeight, double yaw, Vector target, double front, double gap) {
        double rise = target.getY() - feet.getY();
        int level = rise >= FLOOR ? 1 : rise <= -FLOOR ? -1 : 0;
        double angle = Math.toRadians(yaw + 90);
        double x = feet.getX() + Math.cos(angle) * front, z = feet.getZ() + Math.sin(angle) * front;
        // 첫 점은 화면 가운데보다 조금 아래. 내려가는 선은 바닥에 묻히지 않게 눈보다 조금 위에서 시작한다
        double y = feet.getY() + eyeHeight + front * switch (level) {
            case 1 -> -0.5;
            case -1 -> 0.3;
            default -> -0.4;
        };
        List<Vector> dots = new ArrayList<>();
        while (dots.size() < DOTS) {
            double dx = target.getX() - x, dz = target.getZ() - z, left = Math.hypot(dx, dz);
            if (level == 0 && left < 1) break;
            dots.add(new Vector(x, y, z));
            if (left > 1e-6) {
                double turn = Math.IEEEremainder(Math.atan2(dz, dx) - angle, 2 * Math.PI);
                angle += Math.clamp(turn, -TURN, TURN);
            }
            double step = Math.min(gap, left);
            x += Math.cos(angle) * step;
            z += Math.sin(angle) * step;
            y += level != 0 ? level * CLIMB / (DOTS - 1)
                    : step * Math.clamp((target.getY() + 1 - y) / left, -0.5, 0.5);
        }
        return dots;
    }
}
