package kr.ishs.raibit.ishsMinecraftRpg.plan;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.zone.Zones;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** 화면 지도: 게임이 글꼴을 읽고 글자를 놓는 방법대로 계산해서 지도와 화살표가 제자리에 오는지 본다 */
class ScreenPackTest {

    private static final int LEFT = 210;

    /** 글자 그림 하나. 크기와 자리는 화면 칸 */
    private record Glyph(BufferedImage image, int column, int cell, float scale, int height, int ascent, int advance) {}

    private static final Map<Integer, Glyph> glyphs = new HashMap<>();
    private static final Map<Integer, Integer> spaces = new HashMap<>();
    private static final Map<String, byte[]> files = new HashMap<>();
    private static ScreenPack.Built built;

    @BeforeAll
    static void load() throws Exception {
        Zones.load(TestSupport.plugin("zones.yml"), null);
        FloorPlans.load(TestSupport.plugin("plans.yml"), path -> Files.newInputStream(Path.of("configs", "ishsMinecraftRpg").resolve(path)), null);
        built = ScreenPack.build(FloorPlans.all());
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(built.zip()))) {
            for (ZipEntry e; (e = zip.getNextEntry()) != null; ) files.put(e.getName(), zip.readAllBytes());
        }
        JsonObject font = JsonParser.parseString(new String(files.get("assets/ishsrpg/font/map.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        for (JsonElement element : font.getAsJsonArray("providers")) read(element.getAsJsonObject());
    }

    private static void read(JsonObject provider) throws Exception {
        if (provider.get("type").getAsString().equals("space")) {
            provider.getAsJsonObject("advances").entrySet().forEach(e -> spaces.put(e.getKey().codePointAt(0), e.getValue().getAsInt()));
            return;
        }
        String file = provider.get("file").getAsString();
        assertTrue(file.startsWith("ishsrpg:"), file);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(files.get("assets/ishsrpg/textures/" + file.substring(8))));
        int height = provider.get("height").getAsInt(), ascent = provider.get("ascent").getAsInt();
        assertTrue(ascent <= height, file + ": 게임은 ascent 가 height 보다 크면 글꼴을 통째로 버린다");
        String row = provider.getAsJsonArray("chars").get(0).getAsString();
        int cell = image.getWidth() / row.length();
        assertEquals(0, image.getWidth() % row.length(), file);
        assertTrue(cell <= 256 && image.getHeight() <= 256, file + ": 글자 그림은 256 픽셀까지");
        float scale = (float) height / image.getHeight();
        for (int c = 0; c < row.length(); c++) {
            int drawn = 0;
            for (int x = cell - 1; x >= 0 && drawn == 0; x--) {
                for (int y = 0; y < image.getHeight(); y++) if (image.getRGB(c * cell + x, y) >>> 24 != 0) drawn = x + 1;
            }
            assertNull(glyphs.put((int) row.charAt(c), new Glyph(image, c, cell, scale, height, ascent, (int) (0.5 + drawn * scale) + 1)), "글자가 겹침");
        }
    }

    private static int width(String text) {
        return text.chars().map(c -> spaces.containsKey(c) ? spaces.get(c) : glyphs.get(c).advance()).sum();
    }

    /** 그 글자가 화면 가운데에서 몇 칸 떨어져 그려지는지 */
    private static int startOf(String text, int glyph) {
        int x = -width(text) / 2;
        for (int c : text.chars().toArray()) {
            if (c == glyph) return x;
            x += spaces.containsKey(c) ? spaces.get(c) : glyphs.get(c).advance();
        }
        throw new AssertionError("글자가 없음");
    }

    private static int[] glyphsIn(String text) { return text.chars().filter(glyphs::containsKey).toArray(); }

    @Test
    void mapPiecesTouchAndStartAtTheChosenPlace() {
        for (FloorPlans.Plan p : FloorPlans.all()) {
            ScreenPack.Sheet sheet = built.sheets().get(p.id());
            for (ScreenPack.Size size : ScreenPack.Size.values()) {
                String text = ScreenPack.map(sheet, size, LEFT);
                assertEquals(0, width(text), p.id() + ": 폭이 0 이 아니면 가운데 정렬 때문에 자리가 밀린다");
                int expected = -LEFT;
                for (int glyph : glyphsIn(text)) {
                    Glyph g = glyphs.get(glyph);
                    assertEquals(expected, startOf(text, glyph), p.id() + " " + size);
                    assertEquals(7, g.ascent());
                    assertEquals(size.cells(sheet.cellHeight()), g.height());
                    expected += Math.round(g.cell() * g.scale());
                }
                assertEquals(size.cells(sheet.width()) - LEFT, expected);
            }
        }
    }

    /** 화살표의 가운데가, 지도 그림에서 플레이어가 선 블록 위에 온다 */
    @Test
    void theArrowPointsAtThePlayersBlock() {
        for (FloorPlans.Plan p : FloorPlans.all()) {
            ScreenPack.Sheet sheet = built.sheets().get(p.id());
            for (ScreenPack.Size size : ScreenPack.Size.values()) {
                for (int bz = 0; bz < p.blocksDeep(); bz += 3) {
                    for (int bx = 0; bx < p.blocksWide(); bx += 5) {
                        int[] at = ScreenPack.position(p, sheet, size, p.x() + bx + 0.5, p.z() + bz + 0.5);
                        String text = ScreenPack.mark(LEFT, at[0], at[1], (bx + bz) & 15);
                        assertEquals(0, width(text));
                        int glyph = glyphsIn(text)[0];
                        Glyph g = glyphs.get(glyph);
                        // 둘째 보스바 이름은 첫째보다 19칸 아래. 그림 위쪽 5칸에 화살표가 있다
                        double x = startOf(text, glyph) + LEFT + 2.5, y = 19 + 7 - g.ascent() + 2.5;
                        double px = (4 + p.across(p.x() + bx + 0.5) * p.scale()) * size.sixteenths / 16, py = (4 + FloorPlans.TITLE + p.down(p.z() + bz + 0.5) * p.scale()) * size.sixteenths / 16;
                        assertEquals(px, x, 1, p.id() + " " + size + " x");
                        assertEquals(py, y, 1, p.id() + " " + size + " y");
                    }
                }
            }
        }
    }

    @Test
    void destinationAndPlayerHaveDistinctColorsWithoutShiftingTheMap() {
        for (int row : new int[]{5, 50}) {
            String player = ScreenPack.mark(LEFT, 20, row, 0);
            String goal = ScreenPack.destination(LEFT, 70, row, 0);
            assertEquals(0, width(player + goal));
            Glyph red = glyphs.get(glyphsIn(player)[0]), blue = glyphs.get(glyphsIn(goal)[0]);
            assertEquals(red.ascent(), blue.ascent());
            assertEquals(50, startOf(player + goal, glyphsIn(goal)[0]) - startOf(player + goal, glyphsIn(player)[0]));
            assertEquals(0xffe02020, center(red));
            assertEquals(0xff00bbe9, center(blue));
        }
    }

    private static int center(Glyph glyph) {
        return glyph.image().getRGB(glyph.column() * glyph.cell() + glyph.cell() / 2, glyph.cell() / 2);
    }

    @Test
    void arrowHeadTurnsWithThePlayer() {
        assertArrayEquals(new int[]{0, 1}, tip(FloorMapRenderer.direction(0)), "남쪽을 보면 아래");
        assertArrayEquals(new int[]{-1, 0}, tip(FloorMapRenderer.direction(90)), "서쪽을 보면 왼쪽");
        assertArrayEquals(new int[]{0, -1}, tip(FloorMapRenderer.direction(180)), "북쪽을 보면 위");
        assertArrayEquals(new int[]{1, 0}, tip(FloorMapRenderer.direction(-90)), "동쪽을 보면 오른쪽");
    }

    /** 화살표는 앞이 뾰족해서 앞쪽 절반이 뒤쪽 절반보다 가볍다 */
    private static int[] tip(int direction) {
        Glyph g = glyphs.get(glyphsIn(ScreenPack.mark(LEFT, 50, 50, direction))[0]);
        int up = 0, down = 0, left = 0, right = 0, half = g.cell() / 2;
        for (int y = 0; y < g.cell(); y++) {
            for (int x = 0; x < g.cell(); x++) {
                if (g.image().getRGB(g.column() * g.cell() + x, y) >>> 24 < 128) continue;
                if (y < half) up++; else down++;
                if (x < half) left++; else right++;
            }
        }
        int dx = left - right, dy = up - down;
        return Math.abs(dx) > Math.abs(dy) ? new int[]{Integer.signum(dx), 0} : new int[]{0, Integer.signum(dy)};
    }

    @Test
    void sameMapsGiveTheSamePack() {
        assertArrayEquals(built.sha1(), ScreenPack.build(FloorPlans.all()).sha1());
        assertTrue(ScreenPack.same(built.zip(), ScreenPack.build(FloorPlans.all()).zip()));
        assertFalse(ScreenPack.same(built.zip(), ScreenPack.build(FloorPlans.all().subList(0, 3)).zip()), "지도가 다르면 다른 파일");
        assertFalse(ScreenPack.same(built.zip(), "<html>404</html>".getBytes(StandardCharsets.UTF_8)));
        assertTrue(files.containsKey("pack.mcmeta"));
        assertTrue(files.containsKey("assets/minecraft/textures/gui/sprites/boss_bar/pink_background.png"));
    }
}
