package kr.ishs.raibit.ishsMinecraftRpg.skill;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;

/**
 * 스킬 안전 구역 하나 (config.yml 의 skills.safe-zones). 블록 좌표 직육면체이고 양 끝 블록을 포함한다.
 * 안전 구역 안에서는 아무도 스킬을 쓸 수 없고, 안에 있는 플레이어는 스킬 대상이 되지 않는다.
 * 서버 없이 테스트할 수 있도록 월드 이름과 좌표만으로 판정한다.
 */
public final class SafeZone {

    public final String name;
    /** 월드 이름. null 이면 모든 월드에 적용 */
    public final String world;
    public final int minX, minY, minZ, maxX, maxY, maxZ;

    public SafeZone(String name, String world, int x1, int y1, int z1, int x2, int y2, int z2) {
        this.name = name;
        this.world = world;
        this.minX = Math.min(x1, x2);
        this.maxX = Math.max(x1, x2);
        this.minY = Math.min(y1, y2);
        this.maxY = Math.max(y1, y2);
        this.minZ = Math.min(z1, z2);
        this.maxZ = Math.max(z1, z2);
    }

    /** (x, y, z) 실수 좌표가 이 구역 안인지 (블록 좌표로 내림해서 비교) */
    public boolean contains(String worldName, double x, double y, double z) {
        if (world != null && worldName != null && !world.equals(worldName)) return false;
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        return bx >= minX && bx <= maxX && by >= minY && by <= maxY && bz >= minZ && bz <= maxZ;
    }

    /**
     * config.yml 의 skills.safe-zones 목록을 읽는다. 형식이 틀린 항목은 경고 후 건너뛴다.
     * 항목 형식: { name, world(생략 가능), corner1: {x, y, z}, corner2: {x, y, z} }
     */
    public static List<SafeZone> parseList(List<Map<?, ?>> raw, Logger log) {
        List<SafeZone> out = new ArrayList<>();
        if (raw == null) return out;
        int index = 0;
        for (Map<?, ?> entry : raw) {
            index++;
            String name = entry.get("name") == null ? ("#" + index) : String.valueOf(entry.get("name"));
            Object w = entry.get("world");
            String world = w == null || String.valueOf(w).isBlank() ? null : String.valueOf(w).trim();
            int[] c1 = corner(entry.get("corner1"));
            int[] c2 = corner(entry.get("corner2"));
            if (c1 == null || c2 == null) {
                if (log != null) {
                    log.warning("[config.yml] skills.safe-zones 의 '" + name
                            + "' 에 corner1/corner2 의 x, y, z 숫자가 모두 있어야 합니다. 이 구역은 건너뜁니다.");
                }
                continue;
            }
            out.add(new SafeZone(name, world, c1[0], c1[1], c1[2], c2[0], c2[1], c2[2]));
        }
        return out;
    }

    private static int[] corner(Object o) {
        if (!(o instanceof Map<?, ?> m)) return null;
        int[] out = new int[3];
        String[] keys = {"x", "y", "z"};
        for (int i = 0; i < 3; i++) {
            Object v = m.get(keys[i]);
            if (!(v instanceof Number n)) return null;
            out[i] = (int) Math.floor(n.doubleValue());
        }
        return out;
    }
}
