package kr.ishs.raibit.ishsMinecraftRpg.plan;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import kr.ishs.raibit.ishsMinecraftRpg.pack.ItemPackBuilder;
import org.bukkit.map.MapPalette;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * 화면에 고정된 지도의 리소스팩과, 그것을 화면에 띄우는 글자를 만든다.
 *
 * <p>자바 에디션은 리소스팩의 글꼴에서 글자 하나를 그림으로 바꿀 수 있다. 지도 그림과 화살표를 글자로 만들어
 * 보이지 않는 보스바 두 줄의 이름으로 띄운다. 첫 줄이 지도, 둘째 줄이 내 위치다. 클라이언트는 한 줄 안에서는 겹친 글자의
 * 순서를 지켜 주지 않지만 다음 줄은 반드시 위에 그리므로 둘을 나눴다.
 *
 * <p>여기서 "칸"은 게임 화면 배율(GUI 비율)이 적용된 픽셀이다. 전체 화면 1920 x 1080 은 보통 480 x 270 칸이다.
 */
final class ScreenPack {

    static final String NAMESPACE = "ishsrpg";
    static final String FONT = "map";

    /** 지도의 크기. 그림 한 픽셀이 화면의 몇 칸인지 (sixteenths/16). 전체 화면 1920 x 1080 에서는 보통이 그림 그대로의 크기다 */
    enum Size {
        LARGE("크게", 6), MEDIUM("보통", 4), SMALL("작게", 3);

        final String label;
        final int sixteenths;

        Size(String label, int sixteenths) {
            this.label = label;
            this.sixteenths = sixteenths;
        }

        int cells(int pixels) { return pixels * sixteenths / 16; }

        static Size of(String label) {
            for (Size s : values()) if (s.label.equals(label)) return s;
            return null;
        }
    }

    /** 지도 한 장: 가로로 columns 조각. 조각 하나는 cellWidth x cellHeight 픽셀이고 첫 조각의 글자는 크기마다 다르다 */
    record Sheet(int columns, int cellWidth, int cellHeight, int firstChar) {
        int width() { return columns * cellWidth; }
    }

    record Built(byte[] zip, byte[] sha1, Map<String, Sheet> sheets) {}

    /** 지도 둘레의 여백 (그림 픽셀) */
    private static final int MARGIN = 4;
    /** 게임이 글자 하나로 받아 주는 그림은 256 픽셀까지다 */
    private static final int MAX_CELL = 248;
    private static final int PANEL = new Color(28, 30, 42, 190).getRGB(), EDGE = new Color(150, 156, 178, 255).getRGB();

    // 보스바 글자의 자리: 첫 줄의 글자는 화면 위에서 3칸, 다음 줄은 19칸 아래. 글자 그림은 줄보다 (7 - ascent)칸 아래에서 시작한다
    private static final int BASELINE = 7, LINE_GAP = 19;
    private static final int MARK = 5, MARK_PIXELS = MARK * 4, DIRECTIONS = 16, MARK_ROWS = 94;

    // 한 줄에 빨간 내 위치 16방향과 하늘색 목적지 16방향을 함께 넣는다.
    private static final int MARK_COLUMNS = DIRECTIONS * 2;
    private static final int FIRST_SHEET = 0xE000, FIRST_MARK = 0xE100, SPACE_RIGHT = 0xF000, SPACE_LEFT = 0xF010, SPACE_BITS = 10;

    /** 버전마다 글꼴 형식이 같아서 1.21.11 부터 앞으로 나올 버전까지 받는다 */
    private static final int MIN_FORMAT = 75, MAX_FORMAT = 9999;
    private static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();

    private ScreenPack() {}

    static Built build(List<FloorPlans.Plan> plans) {
        Map<String, byte[]> files = new TreeMap<>();
        Map<String, Sheet> sheets = new HashMap<>();
        JsonArray providers = new JsonArray();
        providers.add(spaces());
        int next = FIRST_SHEET;
        for (FloorPlans.Plan p : plans) {
            BufferedImage image = panel(p);
            Sheet sheet = new Sheet(columns(image.getWidth()), image.getWidth() / columns(image.getWidth()), image.getHeight(), next);
            if (sheet.cellHeight() > MAX_CELL) throw new IllegalArgumentException(p.id() + " 지도가 화면에 띄우기에는 너무 깁니다");
            sheets.put(p.id(), sheet);
            files.put("assets/" + NAMESPACE + "/textures/map/" + p.id() + ".png", png(image));
            // 작게는 게임이 픽셀을 건너뛰며 줄이면 글자가 깨지므로 미리 부드럽게 줄인 그림을 쓴다
            files.put("assets/" + NAMESPACE + "/textures/map/" + p.id() + "_small.png", png(threeQuarters(image)));
            for (Size size : Size.values()) {
                StringBuilder row = new StringBuilder();
                for (int c = 0; c < sheet.columns(); c++) row.append((char) next++);
                providers.add(bitmap(size == Size.SMALL ? p.id() + "_small" : p.id(), size.cells(sheet.cellHeight()), BASELINE, row.toString()));
            }
        }
        if (next > FIRST_MARK) throw new IllegalArgumentException("지도가 너무 많습니다");
        for (int y = 0; y < MARK_ROWS; y++) {
            StringBuilder row = new StringBuilder();
            for (int d = 0; d < MARK_COLUMNS; d++) row.append((char) (FIRST_MARK + y * MARK_COLUMNS + d));
            int ascent = LINE_GAP + BASELINE + MARK / 2 - y;
            // ascent 는 그림 높이보다 클 수 없다. 지도 위쪽에서는 아래가 빈 긴 그림을 쓴다
            boolean tall = ascent > MARK;
            providers.add(bitmap(tall ? "mark_tall" : "mark", tall ? tallMark() : MARK, ascent, row.toString()));
        }
        files.put("assets/" + NAMESPACE + "/textures/map/mark.png", png(marks(MARK_PIXELS)));
        files.put("assets/" + NAMESPACE + "/textures/map/mark_tall.png", png(marks(tallMark() * MARK_PIXELS / MARK)));
        JsonObject font = new JsonObject();
        font.add("providers", providers);
        files.put("assets/" + NAMESPACE + "/font/" + FONT + ".json", JSON.toJson(font).getBytes(StandardCharsets.UTF_8));
        // 분홍 보스바의 막대를 투명하게: 이름만 보이게 한다. 다른 곳에서는 분홍 보스바를 쓰지 않는다
        byte[] empty = png(new BufferedImage(182, 5, BufferedImage.TYPE_INT_ARGB));
        for (String part : new String[]{"background", "progress"}) files.put("assets/minecraft/textures/gui/sprites/boss_bar/pink_" + part + ".png", empty);
        JsonObject pack = new JsonObject(), meta = new JsonObject();
        pack.addProperty("description", "RAIBIT 곰솔제 학교 지도");
        pack.addProperty("min_format", MIN_FORMAT);
        pack.addProperty("max_format", MAX_FORMAT);
        meta.add("pack", pack);
        files.put("pack.mcmeta", JSON.toJson(meta).getBytes(StandardCharsets.UTF_8));
        byte[] zip = ItemPackBuilder.zip(files);
        return new Built(zip, ItemPackBuilder.digest(zip), Map.copyOf(sheets));
    }

    /**
     * 두 리소스팩의 내용이 같은지. 압축된 바이트는 자바 버전마다 다를 수 있어서 풀어서 비교하고, 그림은 픽셀로 비교한다.
     */
    static boolean same(byte[] a, byte[] b) {
        try {
            return contents(a).equals(contents(b));
        } catch (IOException | RuntimeException e) {
            return false; // zip 이나 PNG 가 아니다
        }
    }

    private static Map<String, String> contents(byte[] zip) throws IOException {
        Map<String, String> out = new HashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) {
                byte[] bytes = in.readAllBytes();
                if (e.getName().endsWith(".png")) {
                    BufferedImage image = ImageIO.read(new ByteArrayInputStream(bytes));
                    int[] pixels = image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
                    ByteBuffer raw = ByteBuffer.allocate(4 + pixels.length * 4).putInt(image.getWidth());
                    raw.asIntBuffer().put(pixels);
                    bytes = raw.array();
                }
                out.put(e.getName(), HexFormat.of().formatHex(ItemPackBuilder.digest(bytes)));
            }
        }
        return out;
    }

    // ===== 화면에 띄울 글자 =====

    /** 지도 한 장. 왼쪽 끝이 화면 가운데에서 left 칸 왼쪽에 온다. 폭의 합이 0 이라 게임이 가운데 정렬해도 움직이지 않는다 */
    static String map(Sheet sheet, Size size, int left) {
        StringBuilder text = new StringBuilder(space(-left));
        int cell = size.cells(sheet.cellWidth());
        for (int c = 0; c < sheet.columns(); c++) {
            text.append((char) (sheet.firstChar() + size.ordinal() * sheet.columns() + c)).append(space(-1)); // 게임이 글자마다 1칸을 띄운다
        }
        return text.append(space(left - cell * sheet.columns())).toString();
    }

    /** 내 위치 화살표. (x, y) 는 지도 왼쪽 위에서 잰 칸, direction 은 16방향 (0 = 남쪽) */
    static String mark(int left, int x, int y, int direction) {
        int row = Math.max(0, Math.min(MARK_ROWS - 1, y)), start = x - left - MARK / 2;
        return space(start) + (char) (FIRST_MARK + row * MARK_COLUMNS + direction) + space(-start - MARK - 1);
    }

    static String destination(int left, int x, int y, int direction) {
        return mark(left, x, y, DIRECTIONS + direction);
    }

    /** 플레이어의 자리가 지도 왼쪽 위에서 몇 칸인지 {x, y} */
    static int[] position(FloorPlans.Plan p, Sheet sheet, Size size, double x, double z) {
        double px = MARGIN + p.across(x) * p.scale(), py = MARGIN + FloorPlans.TITLE + p.down(z) * p.scale();
        int w = size.cells(sheet.width()), h = size.cells(sheet.cellHeight());
        return new int[]{Math.max(0, Math.min(w - 1, (int) Math.floor(px * size.sixteenths / 16))),
                Math.max(0, Math.min(h - 1, (int) Math.floor(py * size.sixteenths / 16)))};
    }

    private static String space(int cells) {
        StringBuilder s = new StringBuilder();
        int first = cells < 0 ? SPACE_LEFT : SPACE_RIGHT, n = Math.abs(cells);
        for (int bit = 0; bit < SPACE_BITS; bit++) if ((n >> bit & 1) != 0) s.append((char) (first + bit));
        return s.toString();
    }

    // ===== 글꼴 =====

    private static JsonObject spaces() {
        JsonObject advances = new JsonObject(), provider = new JsonObject();
        for (int bit = 0; bit < SPACE_BITS; bit++) {
            advances.addProperty(String.valueOf((char) (SPACE_RIGHT + bit)), 1 << bit);
            advances.addProperty(String.valueOf((char) (SPACE_LEFT + bit)), -(1 << bit));
        }
        provider.addProperty("type", "space");
        provider.add("advances", advances);
        return provider;
    }

    private static JsonObject bitmap(String file, int height, int ascent, String row) {
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", NAMESPACE + ":map/" + file + ".png");
        provider.addProperty("height", height);
        provider.addProperty("ascent", ascent);
        JsonArray chars = new JsonArray();
        chars.add(row);
        provider.add("chars", chars);
        return provider;
    }

    private static int tallMark() { return LINE_GAP + BASELINE + MARK / 2; }

    // ===== 그림 =====

    private static int columns(int width) { return (width + MAX_CELL - 1) / MAX_CELL; }

    private static int roundUp(int n, int unit) { return (n + unit - 1) / unit * unit; }

    /** 반투명한 판 위에 제목과 지도를 올린다. 어느 크기로 줄여도 칸이 딱 떨어지게 16의 배수로 맞춘다 */
    private static BufferedImage panel(FloorPlans.Plan p) {
        FloorPlans.Picture near = p.near();
        int w = near.width() + MARGIN * 2, h = roundUp(near.height() + MARGIN * 2, 16);
        w = roundUp(w, 16 * columns(roundUp(w, 16)));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) out.setRGB(x, y, x < 2 || y < 2 || x >= w - 2 || y >= h - 2 ? EDGE : PANEL);
        }
        byte plain = near.at(0, 0); // 제목 줄의 바탕색
        int shift = (w - FloorPlans.SIZE) / 2;
        for (int y = 0; y < near.height(); y++) {
            for (int x = 0; x < near.width(); x++) {
                byte c = near.at(x, y);
                boolean title = y < FloorPlans.TITLE;
                if (c == 0 || title && (c == plain || x >= FloorPlans.SIZE)) continue;
                out.setRGB(x + (title ? shift : MARGIN), y + MARGIN, color(c));
            }
        }
        return out;
    }

    /** 가로세로를 3/4 로 줄인다. 자바 버전이 달라도 같은 그림이 나오게 직접 계산한다 */
    private static BufferedImage threeQuarters(BufferedImage in) {
        int w = in.getWidth() * 3 / 4, h = in.getHeight() * 3 / 4;
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                // 새 픽셀 하나가 원래 픽셀 4/3 개를 덮는다. 3등분해서 재면 네 조각씩이다
                int a = 0, r = 0, g = 0, b = 0;
                for (int sy = y * 4; sy < y * 4 + 4; sy++) {
                    for (int sx = x * 4; sx < x * 4 + 4; sx++) {
                        int c = in.getRGB(sx / 3, sy / 3), alpha = c >>> 24;
                        a += alpha;
                        r += (c >> 16 & 255) * alpha;
                        g += (c >> 8 & 255) * alpha;
                        b += (c & 255) * alpha;
                    }
                }
                if (a > 0) out.setRGB(x, y, a / 16 << 24 | r / a << 16 | g / a << 8 | b / a);
            }
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private static int color(byte c) { return MapPalette.getColor(c).getRGB(); }

    /** 16방향 화살표를 가로로 늘어놓는다. height 가 더 크면 아래는 비워 둔다 */
    private static BufferedImage marks(int height) {
        BufferedImage out = new BufferedImage(MARK_PIXELS * MARK_COLUMNS, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        double half = MARK_PIXELS / 2.0;
        for (int d = 0; d < MARK_COLUMNS; d++) {
            Path2D arrow = new Path2D.Double();
            arrow.moveTo(0, half - 2);
            arrow.lineTo(6, -half + 3.5);
            arrow.lineTo(0, -half + 6.5);
            arrow.lineTo(-6, -half + 3.5);
            arrow.closePath();
            AffineTransform at = AffineTransform.getTranslateInstance(d * MARK_PIXELS + half, half);
            at.rotate(Math.toRadians((d % DIRECTIONS) * 360.0 / DIRECTIONS)); // 0 = 남쪽(아래), 90도 = 서쪽(왼쪽)
            java.awt.Shape shape = at.createTransformedShape(arrow);
            g.setColor(Color.WHITE);
            g.setStroke(new BasicStroke(3.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(shape);
            g.setColor(d < DIRECTIONS ? new Color(224, 32, 32) : new Color(0, 187, 233));
            g.fill(shape);
        }
        g.dispose();
        // 게임은 그려진 데까지만 글자 폭으로 친다. 거의 투명한 점을 끝에 찍어 방향마다 폭이 달라지지 않게 한다
        for (int d = 1; d <= MARK_COLUMNS; d++) if (out.getRGB(d * MARK_PIXELS - 1, 0) >>> 24 == 0) out.setRGB(d * MARK_PIXELS - 1, 0, 0x01FFFFFF);
        return out;
    }

    private static byte[] png(BufferedImage image) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(image, "png", out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
