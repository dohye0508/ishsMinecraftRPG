package kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit;

import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * RAIBIT 스킬의 계산만 모은 곳. 서버 없이 테스트할 수 있도록 Bukkit 객체를 쓰지 않는다.
 * (블록 정보는 {@link TerrainSafety.Probe} 로 받는다)
 */
public final class RaibitMath {

    private RaibitMath() {}

    /** 뒤쪽 자리를 찾을 때 당겨 오는 간격(블록) */
    static final double STEP = 0.5;
    /** 같은 거리에서 시도하는 높이 차 (같은 높이 → 한 칸 위 → 한 칸 아래) */
    private static final int[] DY = {0, 1, -1};

    /** 마인크래프트 yaw(도)가 바라보는 수평 방향 (x, z) 단위 벡터 */
    public static double[] facing(float yawDegrees) {
        double r = Math.toRadians(yawDegrees);
        return new double[]{-Math.sin(r), Math.cos(r)};
    }

    /**
     * 블록 (x, y, z) 에 발을 디디고 설 수 있는지: 발/머리 칸이 비어 있고(벽/위험 블록 아님),
     * 아래 maxDrop 칸 안에 단단한 바닥(또는 물)이 있어야 한다.
     */
    public static boolean canStand(TerrainSafety.Probe p, int x, int y, int z, int minY, int maxDrop) {
        TerrainSafety.Cell feet = p.at(x, y, z);
        TerrainSafety.Cell head = p.at(x, y + 1, z);
        if (feet == TerrainSafety.Cell.SOLID || head == TerrainSafety.Cell.SOLID) return false;
        return TerrainSafety.isSafeStand(p, x, y, z, minY, maxDrop);
    }

    /**
     * /tp 도착 후보 자리 (블록 가운데 좌표 {x, y, z}), 좋은 순서대로.
     * 대상 (tx, ty, tz) 이 yaw 로 보는 방향의 반대쪽으로 maxDist 부터 minDist 까지 0.5블록씩 당겨 오며,
     * 각 거리에서 같은 높이 → 한 칸 위 → 한 칸 아래를 시도한다. 설 수 없는 자리는 뺀다.
     */
    public static List<double[]> behindSpots(TerrainSafety.Probe p, double tx, double ty, double tz, float yaw,
                                             double maxDist, double minDist, int minY, int maxDrop) {
        List<double[]> out = new ArrayList<>();
        double[] f = facing(yaw);
        double lo = Math.max(0.5, Math.min(minDist, maxDist));
        int baseY = (int) Math.floor(ty);
        for (double d = Math.max(maxDist, lo); d >= lo - 1e-9; d -= STEP) {
            int bx = (int) Math.floor(tx - f[0] * d);
            int bz = (int) Math.floor(tz - f[1] * d);
            for (int dy : DY) {
                int by = baseY + dy;
                if (!canStand(p, bx, by, bz, minY, maxDrop)) continue;
                double[] spot = {bx + 0.5, by, bz + 0.5};
                if (out.stream().noneMatch(s -> s[0] == spot[0] && s[1] == spot[1] && s[2] == spot[2])) out.add(spot);
            }
        }
        return out;
    }

    /**
     * 원격 조종: 피해자가 이번에 움직인 수평 거리 (dx, dz) 중 허용 방향 (ux, uz)(단위 벡터) 성분만 남긴다.
     * 뒤로 가거나 옆으로 가는 입력은 없어지고, 앞으로 가는 거리도 maxStep 을 넘지 않는다. {x, z} 를 돌려준다.
     */
    public static double[] clampAlong(double dx, double dz, double ux, double uz, double maxStep) {
        double along = dx * ux + dz * uz;
        along = Math.max(0, Math.min(maxStep, along));
        return new double[]{ux * along, uz * along};
    }

    /** 봇넷: 줄(leash) 밖으로 더 멀어지는 이동인지 (그런 이동은 막는다) */
    public static boolean leashBlocks(double distFrom, double distTo, double leash) {
        return distTo > leash && distTo > distFrom;
    }

    /** 입력 해킹: 현재 칸(0~8)과 다른 칸. random 은 0~7 사이의 무작위 정수 */
    public static int randomOtherSlot(int current, int random) {
        int r = Math.floorMod(random, 8);
        return r >= current ? r + 1 : r;
    }

    /** 백도어: 지금 쓸 수 있는(경기 시간으로 풀린) 첫 번째 액티브 스킬 (파일에 적힌 순서). 없으면 null */
    public static SkillDef firstUnlocked(Collection<SkillDef> skills, java.util.function.Predicate<SkillDef> unlocked) {
        for (SkillDef s : skills) {
            if (unlocked.test(s)) return s;
        }
        return null;
    }

    /**
     * sudo op 가 끝날 때: 시작할 때 남아 있던 쿨타임이 snapshotMs, 그동안 지난 시간이 elapsedMs 이면
     * 원래 남았어야 할 쿨타임보다 길어진 만큼(관리자 모드 중에 다시 쓴 스킬)을 돌려준다. 줄일 필요 없으면 0.
     */
    public static long cooldownExcess(long nowRemainingMs, long snapshotMs, long elapsedMs) {
        long expected = Math.max(0, snapshotMs - Math.max(0, elapsedMs));
        return Math.max(0, nowRemainingMs - expected);
    }
}
