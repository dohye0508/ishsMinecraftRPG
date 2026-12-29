package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.zone.Zones;
import org.bukkit.Location;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.map.MapPalette;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * 왼손 지도에 그릴 그림들 (plans.yml 과 plans/*.png). 어느 자리에서 어느 그림이 뜨는지도 여기서 정한다.
 * 그림은 월드를 그대로 줄인 것이라 블록 좌표에 배율만 곱하면 그림 위의 자리가 된다.
 */
public final class FloorPlans {

    /** 게임 지도 한 장의 가로·세로 픽셀 */
    static final int SIZE = 128;
    /** 가까이 본 그림의 맨 위에 붙어 있는 제목 줄의 높이 (tools/floor-plans 의 TITLE 과 같아야 한다) */
    static final int TITLE = 13;
    /** 제목 줄을 뺀, 그림이 보이는 부분의 높이 */
    static final int VIEW = SIZE - TITLE;
    private static final int DEFAULT_SCALE = 4;
    /** 건물 바깥(투명한 곳)의 색 */
    private static final Color BACKGROUND = new Color(76, 83, 106);

    /** 지도 색 번호로 바꾼 그림. 0 은 투명 */
    record Picture(int width, int height, byte[] pixels) {
        byte at(int x, int y) {
            return x < 0 || y < 0 || x >= width || y >= height ? 0 : pixels[y * width + x];
        }
    }

    /**
     * 그림 한 벌. (x, z) 는 북서쪽 모서리, [minY, maxY) 는 뜨는 발 높이.
     *
     * @param turned 그림이 남쪽을 위로 두고 180도 돌아가 있는지
     * @param near  제목 줄 + 한 블록이 scale 픽셀인 그림
     * @param whole 전체를 한 장에 담는 작은 그림
     */
    record Plan(String id, int x, int z, double minY, double maxY, boolean outdoors, boolean turned, int scale, Picture near, Picture whole, byte[] titleRow) {
        int blocksWide() { return near.width() / scale; }

        int blocksDeep() { return (near.height() - TITLE) / scale; }

        /** 그 X 가 그림의 왼쪽 끝에서 몇 블록인지 */
        double across(double px) { return turned ? blocksWide() - (px - x) : px - x; }

        /** 그 Z 가 그림의 위쪽 끝(제목 줄 아래)에서 몇 블록인지 */
        double down(double pz) { return turned ? blocksDeep() - (pz - z) : pz - z; }

        /** 그 방향을 볼 때 화살표가 가리킬 방향 (0 = 아래) */
        float turn(float yaw) { return turned ? yaw + 180 : yaw; }

        /** 그 자리가 그림 안(건물 안)인지 */
        boolean covers(double px, double pz) {
            int gx = (int) Math.floor(across(px) * scale);
            if (gx < 0 || gx >= near.width()) return false;
            int gz = (int) Math.floor(down(pz) * scale);
            return gz >= 0 && gz + TITLE < near.height() && near.at(gx, gz + TITLE) != 0;
        }
    }

    /** 지금 보이는 부분: 그림의 (left, top) 픽셀이 화면 왼쪽 위에 오고, 한 픽셀을 zoom 배로 그린다. perBlock 은 한 블록당 픽셀 수 */
    record Frame(Picture picture, int skipRows, int left, int top, int zoom, double perBlock) {
        double markX(Plan plan, double x) { return plan.across(x) * perBlock - left; }
        double markY(Plan plan, double z) { return plan.down(z) * perBlock - top + TITLE; }
    }

    private static volatile List<Plan> plans = List.of();
    private static final AtomicLong VERSION = new AtomicLong();
    private static volatile boolean enabled;
    private static volatile boolean defaultOn = true;
    private static volatile boolean screen = true;
    private static volatile int screenLeft = 210;
    private static volatile String screenUrl = "";
    private static byte background;

    private FloorPlans() {}

    /** 그림 파일을 여는 방법. 없으면 null */
    public interface Files {
        InputStream open(String path) throws IOException;
    }

    public static void load(FileConfiguration c, Files files, Logger log) {
        enabled = c.getBoolean("enabled", true);
        defaultOn = c.getBoolean("default-on", true);
        screen = c.getBoolean("screen.enabled", true);
        screenLeft = c.getInt("screen.left", 210);
        screenUrl = c.getString("screen.url", "").trim();
        background = MapPalette.matchColor(BACKGROUND);
        List<Plan> out = new ArrayList<>();
        ConfigurationSection section = enabled ? c.getConfigurationSection("plans") : null;
        if (section != null) {
            Map<Integer, Byte> palette = new HashMap<>();
            for (String id : section.getKeys(false)) {
                try {
                    out.add(read(section, id, files, palette));
                } catch (IOException | IllegalArgumentException e) {
                    if (log != null) log.warning("[plans.yml] '" + id + "' 지도를 건너뜁니다: " + e.getMessage());
                }
            }
        }
        plans = List.copyOf(out);
        VERSION.incrementAndGet();
    }

    static long version() { return VERSION.get(); }

    private static Plan read(ConfigurationSection section, String id, Files files, Map<Integer, Byte> palette) throws IOException {
        List<Integer> corner = section.getIntegerList(id + ".corner");
        List<Double> y = section.getDoubleList(id + ".y");
        boolean outdoors = section.getBoolean(id + ".outdoors");
        int scale = section.getInt(id + ".scale", DEFAULT_SCALE);
        if (corner.size() != 2) throw new IllegalArgumentException("corner 는 [X, Z] 여야 합니다");
        if (!outdoors && (y.size() != 2 || y.get(0) >= y.get(1))) throw new IllegalArgumentException("y 는 [부터, 미만] 이어야 합니다");
        if (scale < 1) throw new IllegalArgumentException("scale 은 1 이상이어야 합니다");
        Picture near = picture(files, "plans/" + id + ".png", palette), whole = picture(files, "plans/" + id + "_all.png", palette);
        if (near.width() < SIZE || near.height() <= TITLE) throw new IllegalArgumentException(id + ".png 가 너무 작습니다");
        if (whole.width() > SIZE || whole.height() > VIEW) throw new IllegalArgumentException(id + "_all.png 가 지도 한 장보다 큽니다");
        return new Plan(id, corner.get(0), corner.get(1), outdoors ? Double.NEGATIVE_INFINITY : y.get(0),
                outdoors ? Double.POSITIVE_INFINITY : y.get(1), outdoors, section.getBoolean(id + ".turned"), scale, near, whole,
                computeTitleRow(near));
    }

    private static Picture picture(Files files, String path, Map<Integer, Byte> palette) throws IOException {
        BufferedImage image;
        try (InputStream in = files.open(path)) {
            if (in == null) throw new IOException(path + " 파일이 없습니다");
            image = ImageIO.read(in);
        }
        if (image == null) throw new IOException(path + " 는 PNG 그림이 아닙니다");
        int w = image.getWidth(), h = image.getHeight();
        byte[] pixels = new byte[w * h];
        for (int i = 0; i < pixels.length; i++) {
            int argb = image.getRGB(i % w, i / w);
            if (argb >>> 24 < 128) continue;
            pixels[i] = palette.computeIfAbsent(argb & 0xFFFFFF, rgb -> MapPalette.matchColor(new Color(rgb)));
        }
        return new Picture(w, h, pixels);
    }

    public static boolean defaultOn() { return defaultOn; }

    /** 자바 플레이어에게는 손 대신 화면에 고정해서 띄울지 */
    static boolean screen() { return screen; }

    /** 지도의 왼쪽 끝이 화면 가운데에서 몇 칸 왼쪽인지 */
    static int screenLeft() { return screenLeft; }

    /** 화면 지도의 리소스팩을 올려 둔 주소. 비어 있으면 서버가 직접 내려보낸다 */
    static String screenUrl() { return screenUrl; }

    static List<Plan> all() { return plans; }

    /** 그 자리에서 보여 줄 그림. 학교 밖, 들어갈 수 없는 건물, 다른 월드면 null */
    static Plan at(Location loc) {
        if (!enabled || !FestivalGame.isMain(loc.getWorld())) return null;
        return at(loc.getX(), loc.getY(), loc.getZ());
    }

    static Plan at(double x, double y, double z) {
        Zones.Zone zone = Zones.at(x, z);
        if (!zone.enter() || zone.id().equals(Zones.OUTSIDE)) return null;
        Plan campus = null;
        for (Plan p : plans) {
            if (p.outdoors()) campus = p;
            else if (y >= p.minY() && y < p.maxY() && p.covers(x, z)) return p;
        }
        return campus;
    }

    /** 가까이 볼 때는 내 위치가 가운데 오되 그림 끝에서는 멈춘다. 전체를 볼 때는 들어가는 만큼 키워 가운데에 놓는다. */
    static Frame frame(Plan p, boolean whole, double x, double z) {
        if (!whole) {
            double mx = p.across(x) * p.scale(), my = p.down(z) * p.scale();
            int left = scroll(mx, SIZE, p.near().width()), top = scroll(my, VIEW, p.near().height() - TITLE);
            return new Frame(p.near(), TITLE, left, top, 1, p.scale());
        }
        Picture small = p.whole();
        int zoom = Math.max(1, Math.min(SIZE / small.width(), VIEW / small.height()));
        int left = -(SIZE - small.width() * zoom) / 2, top = -(VIEW - small.height() * zoom) / 2;
        double perBlock = (double) small.width() * zoom / p.blocksWide();
        return new Frame(small, 0, left, top, zoom, perBlock);
    }

    private static int scroll(double mark, int view, int size) {
        if (size <= view) return -(view - size) / 2;
        return Math.max(0, Math.min(size - view, (int) Math.round(mark) - view / 2));
    }

    /** 화면 한 장(128 x 128)을 그린다 */
    static void draw(Plan p, Frame f, byte[] out) {
        System.arraycopy(p.titleRow(), 0, out, 0, SIZE * TITLE);
        for (int y = 0; y < VIEW; y++) {
            for (int x = 0; x < SIZE; x++) {
                int px = Math.floorDiv(x + f.left(), f.zoom()), py = Math.floorDiv(y + f.top(), f.zoom());
                byte c = py < 0 ? 0 : f.picture().at(px, py + f.skipRows());
                out[(y + TITLE) * SIZE + x] = c == 0 ? background : c;
            }
        }
    }

    private static byte[] computeTitleRow(Picture near) {
        byte[] row = new byte[SIZE * TITLE];
        for (int i = 0; i < row.length; i++) {
            byte c = near.at(i % SIZE, i / SIZE);
            row[i] = c == 0 ? background : c;
        }
        return row;
    }
}
