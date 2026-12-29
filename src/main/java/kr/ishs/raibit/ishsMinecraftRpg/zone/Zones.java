package kr.ishs.raibit.ishsMinecraftRpg.zone;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * 맵을 건물별로 나눈 구역 (zones.yml). 플레이어가 지금 어느 건물에 있는지 알아낼 때 쓴다.
 * <ul>
 *   <li>코드: {@code Zones.of(player).id()} 예) "main", "school_outside", "outside"</li>
 *   <li>다른 플러그인: {@code %ishsrpg_zone%} (ID), {@code %ishsrpg_zone_name%} (이름)</li>
 * </ul>
 * 따로 저장해 두는 값이 아니라 물어볼 때마다 지금 위치로 계산하므로, 텔레포트하거나 탈것을 타도 항상 맞다.
 * 높이는 보지 않는다. (지하부터 옥상 위 하늘까지 같은 구역)
 */
public final class Zones {

    /** 어느 구역에도 들지 않는 곳(학교 밖, 바다, 다른 월드)의 ID */
    public static final String OUTSIDE = "outside";
    private static final long MAX_GRID_AREA = 1_000_000L;
    private static final int MAX_GRID_ZONES = 254;

    /** 구역 하나. enter 가 false 면 플레이어가 들어갈 수 없다. message 는 막을 때 보여 줄 그 구역만의 안내 (없으면 null) */
    public record Zone(String id, String name, boolean enter, String message, List<Polygon> polygons, int minX, int minZ, int maxX, int maxZ) {
        boolean contains(double x, double z) {
            if (x < minX || x > maxX || z < minZ || z > maxZ) return false;
            for (Polygon p : polygons) if (p.contains(x, z)) return true;
            return false;
        }
    }

    /** 블록 모서리 좌표를 이은 다각형 */
    record Polygon(int[] x, int[] z, int minX, int minZ, int maxX, int maxZ) {

        static Polygon of(int[] x, int[] z) {
            int minX = x[0], maxX = x[0], minZ = z[0], maxZ = z[0];
            for (int i = 1; i < x.length; i++) {
                minX = Math.min(minX, x[i]);
                maxX = Math.max(maxX, x[i]);
                minZ = Math.min(minZ, z[i]);
                maxZ = Math.max(maxZ, z[i]);
            }
            return new Polygon(x, z, minX, minZ, maxX, maxZ);
        }

        boolean contains(double px, double pz) {
            if (px < minX || px > maxX || pz < minZ || pz > maxZ) return false;
            boolean in = false;
            for (int i = 0, j = x.length - 1; i < x.length; j = i++) {
                if ((z[i] > pz) != (z[j] > pz)
                        && px < (double) (x[j] - x[i]) * (pz - z[i]) / (z[j] - z[i]) + x[i]) in = !in;
            }
            return in;
        }
    }

    private record GridIndex(int minX, int minZ, int width, int height, byte[] cells, Zone[] table) {}

    private static volatile List<Zone> zones = List.of();
    private static volatile Zone outside = new Zone(OUTSIDE, OUTSIDE, true, null, List.of(), 0, 0, -1, -1);
    private static volatile GridIndex index;
    private static final AtomicLong VERSION = new AtomicLong();
    /** 크리에이티브·관전 모드는 막힌 구역에도 들어갈 수 있는지 (건축용) */
    private static volatile boolean buildersCanEnter = true;

    private Zones() {}

    /** zones.yml 을 읽는다. 형식이 틀린 구역은 경고하고 건너뛴다. */
    public static void load(FileConfiguration c, Logger log) {
        List<Zone> out = new ArrayList<>();
        ConfigurationSection section = c.getConfigurationSection("zones");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                List<Polygon> polygons = polygons(section.getList(id + ".polygons"));
                if (polygons == null) {
                    if (log != null) log.warning("[zones.yml] '" + id
                            + "' 의 polygons 는 [X, Z] 정수 점이 3개 이상 있어야 합니다. 이 구역은 건너뜁니다.");
                    continue;
                }
                int minX = polygons.get(0).minX(), maxX = polygons.get(0).maxX();
                int minZ = polygons.get(0).minZ(), maxZ = polygons.get(0).maxZ();
                for (int i = 1; i < polygons.size(); i++) {
                    Polygon p = polygons.get(i);
                    minX = Math.min(minX, p.minX());
                    maxX = Math.max(maxX, p.maxX());
                    minZ = Math.min(minZ, p.minZ());
                    maxZ = Math.max(maxZ, p.maxZ());
                }
                out.add(new Zone(id, section.getString(id + ".name", id), section.getBoolean(id + ".enter", true),
                        section.getString(id + ".message"), polygons, minX, minZ, maxX, maxZ));
            }
        }
        Zone nextOutside = new Zone(OUTSIDE, c.getString("outside-name", OUTSIDE), true, null, List.of(), 0, 0, -1, -1);
        List<Zone> immutable = List.copyOf(out);
        zones = immutable;
        outside = nextOutside;
        index = buildIndex(immutable, nextOutside);
        buildersCanEnter = c.getBoolean("builders-can-enter", true);
        VERSION.incrementAndGet();
    }

    public static long version() {
        return VERSION.get();
    }

    private static GridIndex buildIndex(List<Zone> zoneList, Zone outsideZone) {
        if (zoneList.isEmpty() || zoneList.size() > MAX_GRID_ZONES) return null;
        int minX = zoneList.get(0).minX(), maxX = zoneList.get(0).maxX();
        int minZ = zoneList.get(0).minZ(), maxZ = zoneList.get(0).maxZ();
        for (int i = 1; i < zoneList.size(); i++) {
            Zone z = zoneList.get(i);
            minX = Math.min(minX, z.minX());
            maxX = Math.max(maxX, z.maxX());
            minZ = Math.min(minZ, z.minZ());
            maxZ = Math.max(maxZ, z.maxZ());
        }
        long widthLong = (long) maxX - minX + 1L;
        long heightLong = (long) maxZ - minZ + 1L;
        if (widthLong <= 0 || heightLong <= 0 || widthLong * heightLong > MAX_GRID_AREA) return null;
        int width = (int) widthLong;
        int height = (int) heightLong;
        byte[] cells = new byte[width * height];
        Zone[] table = new Zone[zoneList.size() + 1];
        table[0] = outsideZone;
        for (int i = 0; i < zoneList.size(); i++) {
            table[i + 1] = zoneList.get(i);
        }
        for (int i = 0; i < zoneList.size(); i++) {
            Zone zone = zoneList.get(i);
            byte idByte = (byte) (i + 1);
            int zEnd = Math.min(zone.maxZ(), minZ + height - 1);
            int xEnd = Math.min(zone.maxX(), minX + width - 1);
            for (int bz = zone.minZ(); bz <= zEnd; bz++) {
                int row = (bz - minZ) * width;
                double cz = bz + 0.5;
                for (int bx = zone.minX(); bx <= xEnd; bx++) {
                    int idx = row + (bx - minX);
                    if (cells[idx] != 0) continue;
                    if (zone.contains(bx + 0.5, cz)) cells[idx] = idByte;
                }
            }
        }
        return new GridIndex(minX, minZ, width, height, cells, table);
    }

    private static List<Polygon> polygons(List<?> raw) {
        if (raw == null || raw.isEmpty()) return null;
        List<Polygon> out = new ArrayList<>();
        for (Object o : raw) {
            if (!(o instanceof List<?> points) || points.size() < 3) return null;
            int[] x = new int[points.size()], z = new int[points.size()];
            for (int i = 0; i < x.length; i++) {
                if (!(points.get(i) instanceof List<?> p) || p.size() != 2
                        || !(p.get(0) instanceof Integer px) || !(p.get(1) instanceof Integer pz)) return null;
                x[i] = px;
                z[i] = pz;
            }
            out.add(Polygon.of(x, z));
        }
        return List.copyOf(out);
    }

    /** 플레이어가 지금 있는 구역. 어디에도 들지 않거나 학교가 없는 월드면 {@link #OUTSIDE} (null 을 돌려주지 않는다) */
    public static Zone of(Player player) {
        return at(player.getLocation());
    }

    public static Zone at(Location loc) {
        return FestivalGame.isMain(loc.getWorld()) ? at(loc.getX(), loc.getZ()) : outside;
    }

    /** 학교 월드의 (x, z) 가 든 구역. 블록 가운데로 판정하고, 겹치면 zones.yml 에서 위에 적힌 구역이 이긴다. */
    public static Zone at(double x, double z) {
        double fx = Math.floor(x), fz = Math.floor(z);
        GridIndex g = index;
        if (g != null) {
            if (fx < g.minX() || fz < g.minZ() || fx >= g.minX() + g.width() || fz >= g.minZ() + g.height()) {
                return g.table()[0];
            }
            int dx = (int) fx - g.minX();
            int dz = (int) fz - g.minZ();
            return g.table()[g.cells()[dz * g.width() + dx] & 0xFF];
        }
        return polygonLookup(x, z);
    }

    static Zone polygonLookup(double x, double z) {
        double cx = Math.floor(x) + 0.5, cz = Math.floor(z) + 0.5;
        for (Zone zone : zones) if (zone.contains(cx, cz)) return zone;
        return outside;
    }

    public static List<Zone> all() { return zones; }

    static boolean buildersCanEnter() { return buildersCanEnter; }

    /**
     * 막힌 구역으로 들어가려는 이동을 어디서 멈출지. 벽에 비스듬히 부딪혔을 때처럼 막히지 않은 방향으로는 미끄러진다.
     *
     * @return 대신 갈 {x, z}. 막을 필요가 없거나 이미 안에 있으면 null
     */
    static double[] stop(double fromX, double fromZ, double toX, double toZ) {
        if (at(toX, toZ).enter() || !at(fromX, fromZ).enter()) return null;
        if (at(toX, fromZ).enter()) return new double[]{toX, fromZ};
        if (at(fromX, toZ).enter()) return new double[]{fromX, toZ};
        return new double[]{fromX, fromZ};
    }
}
