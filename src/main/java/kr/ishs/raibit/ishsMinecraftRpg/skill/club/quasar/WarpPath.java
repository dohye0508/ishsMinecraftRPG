package kr.ishs.raibit.ishsMinecraftRpg.skill.club.quasar;

import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety.Cell;

/**
 * QUASAR "워프" 의 도착 지점 계산. 서버 없이 테스트할 수 있게 {@link TerrainSafety.Probe} 만 쓴다.
 *
 * <p>방법: 눈 위치에서 보는 방향으로 조금씩 나아가다 단단한 블록(벽)에 막히면 멈춘다 (벽은 통과하지 못함).
 * 그다음 갈 수 있는 가장 먼 곳부터 거꾸로 돌아오며, 발 칸과 머리 칸(2칸 높이)이 비어 있고
 * 위험 블록(용암, 불 등)이 없으며 maxDrop 블록 안에 바닥이 있는 첫 지점을 고른다.
 * 발 칸이 바닥 블록에 걸리면 눈 높이 칸까지 위로 올려 가며(바닥 위에 서기) 확인한다.</p>
 */
public final class WarpPath {

    private WarpPath() {}

    /** 도착 블록 좌표(발 위치)와 눈 위치에서 그곳까지 나아간 거리 */
    public record Spot(int x, int y, int z, double distance) {}

    /**
     * @param ex,ey,ez    눈 위치
     * @param dx,dy,dz    방향 (길이는 상관없음)
     * @param maxDistance 최대 이동 거리 (블록)
     * @param eyeHeight   발에서 눈까지 높이 (블록)
     * @param step        살펴보는 간격 (블록)
     * @param minDistance 이보다 가까운 곳은 도착 지점으로 치지 않는다 (블록)
     * @param minY        월드 최저 높이 (공허 판정)
     * @param maxDrop     도착 지점 아래로 이 블록 수 안에 바닥이 있어야 한다
     * @return 도착 지점, 없으면 null
     */
    public static Spot find(TerrainSafety.Probe p, double ex, double ey, double ez, double dx, double dy, double dz,
                            double maxDistance, double eyeHeight, double step, double minDistance, int minY, int maxDrop) {
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1e-9 || maxDistance <= 0 || step <= 0) return null;
        double ux = dx / len, uy = dy / len, uz = dz / len;

        // 1) 벽에 막히기 전까지 갈 수 있는 거리
        double reach = 0;
        for (double t = step; t <= maxDistance + 1e-9; t += step) {
            Cell c = p.at(floor(ex + ux * t), floor(ey + uy * t), floor(ez + uz * t));
            if (c == Cell.SOLID) break;
            reach = t;
        }

        // 2) 가장 먼 곳부터 안전한 도착 지점 찾기
        for (double t = reach; t >= minDistance - 1e-9; t -= step) {
            int bx = floor(ex + ux * t);
            int bz = floor(ez + uz * t);
            int by = floor(ey + uy * t - eyeHeight + 1e-6);
            int eyeY = floor(ey + uy * t);
            // 발 칸이 바닥에 묻히면 눈 높이 칸까지 한 칸씩 올려 본다 (아래를 보고 쓸 때 바닥 위에 서기)
            for (int y = by; y <= Math.max(by, eyeY); y++) {
                if (isStandable(p, bx, y, bz, minY, maxDrop)) return new Spot(bx, y, bz, t);
            }
        }
        return null;
    }

    /** (x, y, z) 를 발 칸으로 설 수 있는지: 발/머리 칸이 비어 있고 위험하지 않으며, maxDrop 안에 바닥이 있다 */
    public static boolean isStandable(TerrainSafety.Probe p, int x, int y, int z, int minY, int maxDrop) {
        if (y < minY) return false;
        if (p.at(x, y, z) == Cell.SOLID || p.at(x, y + 1, z) == Cell.SOLID) return false;
        return TerrainSafety.isSafeStand(p, x, y, z, minY, maxDrop);
    }

    private static int floor(double v) {
        return (int) Math.floor(v);
    }
}
