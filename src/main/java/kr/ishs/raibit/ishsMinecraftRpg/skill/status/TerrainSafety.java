package kr.ishs.raibit.ishsMinecraftRpg.skill.status;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.util.Vector;

import java.util.EnumSet;
import java.util.Set;

/**
 * 조종/밀치기로 플레이어를 움직일 때의 지형 안전 판정.
 * 용암/불/공허 쪽이나, 허용 낙차(config.yml 의 skills.control-max-drop)보다 높은 곳에서 떨어지는 쪽이면 위험으로 본다.
 * 위험하면 호출한 쪽이 수평 속도를 0 으로 만든다. 판정 자체는 {@link Probe} 만 쓰므로 서버 없이 테스트할 수 있다.
 */
public final class TerrainSafety {

    private TerrainSafety() {}

    /** 블록 한 칸의 성질 */
    public enum Cell { SOLID, PASSABLE, WATER, DANGER }

    /** 블록 좌표 → 성질 */
    @FunctionalInterface
    public interface Probe {
        Cell at(int x, int y, int z);
    }

    /** 미리 내다보는 최대 거리(블록) */
    static final double MAX_LOOKAHEAD = 8.0;

    /**
     * 발 위치 블록 (x, y, z) 에 서는 것이 안전한지.
     * 발/머리 칸이 위험 블록이면 위험, 발 칸이 막혀 있으면(벽) 부딪힐 뿐이라 안전,
     * 그렇지 않으면 아래로 maxDrop+1 칸 안에 단단한 바닥(또는 물)이 있어야 안전하다.
     */
    public static boolean isSafeStand(Probe p, int x, int y, int z, int minY, int maxDrop) {
        Cell feet = p.at(x, y, z);
        Cell head = p.at(x, y + 1, z);
        if (feet == Cell.DANGER || head == Cell.DANGER) return false;
        if (feet == Cell.SOLID) return true; // 벽에 막힘 (이동이 일어나지 않음)
        if (feet == Cell.WATER) return true;
        for (int k = 1; k <= maxDrop + 1; k++) {
            int yy = y - k;
            if (yy < minY) return false; // 공허
            Cell c = p.at(x, yy, z);
            if (c == Cell.DANGER) return false;
            if (c == Cell.SOLID || c == Cell.WATER) return true;
        }
        return false; // 너무 높은 낙차
    }

    /**
     * (x, y, z) 에서 수평 방향 (dx, dz) 로 움직여도 안전한지. 0.5 블록 간격으로 움직일 거리만큼(최소 1블록) 내다본다.
     */
    public static boolean isSafeMove(Probe p, double x, double y, double z, double dx, double dz, int minY, int maxDrop) {
        double len = Math.hypot(dx, dz);
        if (len < 1e-6) return true;
        double ux = dx / len, uz = dz / len;
        double ahead = Math.min(MAX_LOOKAHEAD, Math.max(1.0, len) + 0.5);
        int fy = (int) Math.floor(y);
        for (double t = 0.5; t <= ahead + 1e-9; t += 0.5) {
            int bx = (int) Math.floor(x + ux * t);
            int bz = (int) Math.floor(z + uz * t);
            if (!isSafeStand(p, bx, fy, bz, minY, maxDrop)) return false;
        }
        return true;
    }

    // ===== 서버 버전 =====

    private static final Set<Material> DANGER = EnumSet.noneOf(Material.class);

    static {
        for (String name : new String[]{"LAVA", "FIRE", "SOUL_FIRE", "MAGMA_BLOCK", "CAMPFIRE", "SOUL_CAMPFIRE",
                "CACTUS", "SWEET_BERRY_BUSH", "WITHER_ROSE", "POWDER_SNOW", "LAVA_CAULDRON"}) {
            Material m = Material.getMaterial(name);
            if (m != null) DANGER.add(m);
        }
    }

    /** 실제 월드를 보는 Probe. 불러오지 않은 청크는 위험으로 본다 */
    public static Probe worldProbe(World world) {
        return (x, y, z) -> {
            if (!world.isChunkLoaded(x >> 4, z >> 4)) return Cell.DANGER;
            if (y < world.getMinHeight()) return Cell.DANGER;
            if (y >= world.getMaxHeight()) return Cell.PASSABLE;
            Block b = world.getBlockAt(x, y, z);
            Material m = b.getType();
            if (DANGER.contains(m)) return Cell.DANGER;
            if (m == Material.WATER || m == Material.BUBBLE_COLUMN) return Cell.WATER;
            return b.isPassable() ? Cell.PASSABLE : Cell.SOLID;
        };
    }

    /**
     * 속도 v 로 움직일 때 위험하면 수평 성분을 0 으로 만든 새 속도를, 안전하면 v 그대로를 돌려준다.
     * 수평 이동 거리는 속도 크기의 약 4배(블록)로 어림한다.
     */
    public static Vector safeVelocity(Location from, Vector v, int maxDrop) {
        World w = from.getWorld();
        if (w == null) return new Vector(0, v.getY(), 0);
        double dx = v.getX() * 4.0, dz = v.getZ() * 4.0;
        if (isSafeMove(worldProbe(w), from.getX(), from.getY(), from.getZ(), dx, dz, w.getMinHeight(), maxDrop)) return v;
        return new Vector(0, v.getY(), 0);
    }
}
