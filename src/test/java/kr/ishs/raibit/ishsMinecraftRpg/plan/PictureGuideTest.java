package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.map.MapPalette;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** plans.yml 의 guide: 그림이 맞게 들어 있고, 방이 닫혀 있으며, 누르는 쪽과 쪽 번호가 맞는지 */
class PictureGuideTest {

    private static final FloorPlans.Files CONFIGS = path -> Files.newInputStream(Path.of("configs", "ishsMinecraftRpg").resolve(path));

    private static GuideBooth booth() {
        ConfigurationSection guide = TestSupport.plugin("plans.yml").getConfigurationSection("guide");
        guide.set("enabled", true); // 꺼 두어도 다시 켰을 때 쓸 그림과 자리는 맞아야 한다
        return GuideBooth.read(guide);
    }

    private static GuideBooth booth(String facing, int width, int height) {
        YamlConfiguration c = new YamlConfiguration();
        c.set("corner", List.of(100, 200, 100));
        c.set("facing", facing);
        c.set("size", List.of(width, height));
        c.set("block", "BLACK_CONCRETE");
        c.set("pages", List.of("a"));
        return GuideBooth.read(c);
    }

    @Test
    void everyPictureFitsTheWall() throws Exception {
        GuideBooth booth = booth();
        assertEquals(List.of("guide_1", "guide_2", "guide_3", "guide_4"), booth.pages());
        for (String page : booth.pages()) {
            BufferedImage image = WorldBoard.open(CONFIGS, "plans/" + page + ".png", booth.wall());
            byte[] pixels = PictureGuide.dither(image);
            assertEquals(5 * 7 * 128 * 128, pixels.length);
            for (byte b : pixels) assertNotEquals(0, b, page); // 투명한 곳이 없다
        }
    }

    @Test
    void missingOrWrongPictureIsRefused() {
        WorldBoard.Settings wall = booth().wall();
        assertThrows(IOException.class, () -> WorldBoard.open(path -> null, "plans/none.png", wall));
        assertThrows(IOException.class, () -> WorldBoard.open(path -> new ByteArrayInputStream(new byte[8]), "plans/broken.png", wall));
        assertThrows(IOException.class, () -> WorldBoard.open(CONFIGS, "plans/world_board.png", wall)); // 크기가 다르다
    }

    /** 지도에 없는 색도 넓게 보면 원래 색과 비슷해야 한다 */
    @Test
    @SuppressWarnings({"deprecation", "removal"})
    void ditheringKeepsTheAverageColor() {
        Color mixed = new Color(130, 120, 110);
        BufferedImage image = new BufferedImage(128, 128, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 128; x++) for (int y = 0; y < 128; y++) image.setRGB(x, y, mixed.getRGB());
        long red = 0, green = 0, blue = 0;
        for (byte b : PictureGuide.dither(image)) {
            Color c = MapPalette.getColor(b);
            red += c.getRed();
            green += c.getGreen();
            blue += c.getBlue();
        }
        int n = 128 * 128;
        assertEquals(mixed.getRed(), red / (double) n, 3);
        assertEquals(mixed.getGreen(), green / (double) n, 3);
        assertEquals(mixed.getBlue(), blue / (double) n, 3);
    }

    @Test
    void pagesTurnBothWaysAndEndAfterTheLast() {
        assertEquals(1, GuideBooth.turned(0, 1, 4));
        assertEquals(0, GuideBooth.turned(0, -1, 4));
        assertEquals(2, GuideBooth.turned(3, -1, 4));
        assertEquals(4, GuideBooth.turned(3, 1, 4)); // 끝
    }

    @Test
    void standsInTheAirInsideOneChunk() {
        GuideBooth booth = booth();
        assertArrayEquals(new double[]{295.5, 301, 205.5}, booth.from(0, 0, 0));
        assertEquals(180f, booth.yaw());
        int[] room = booth.bounds();
        assertArrayEquals(new int[]{290, 298, 196, 300, 309, 206}, room);
        assertEquals(room[0] >> 4, room[3] >> 4);
        assertEquals(room[2] >> 4, room[5] >> 4);
        assertTrue(booth.contains(295.5, 301, 205.5));
        assertFalse(booth.contains(295.5, 310, 205.5));
        assertFalse(booth.contains(301, 301, 205.5));
    }

    /** 어느 쪽을 보게 하든: 그림과 서는 자리는 비어 있고, 서는 자리에서 한 칸도 벗어날 수 없고, 눈앞은 트여 있다 */
    @Test
    void roomIsClosedAndTheViewIsOpen() {
        for (GuideBooth booth : List.of(booth(), booth("north", 5, 7), booth("east", 4, 3), booth("west", 9, 6))) {
            Map<GuideBooth.Cell, Material> blocks = booth.blocks();
            for (int c = 0; c < booth.wall().width(); c++) for (int r = 0; r < booth.wall().height(); r++) {
                int[] at = booth.wall().frame(c, r), behind = booth.wall().wall(c, r);
                assertFalse(blocks.containsKey(new GuideBooth.Cell(at[0], at[1], at[2])));
                assertEquals(Material.BLACK_CONCRETE, blocks.get(new GuideBooth.Cell(behind[0], behind[1], behind[2])));
            }
            assertNull(blocks.get(cell(booth, 0, 0, 0)));
            assertNull(blocks.get(cell(booth, 0, 1, 0)));
            assertEquals(Material.BARRIER, blocks.get(cell(booth, 0, -1, 0)));
            assertEquals(Material.BARRIER, blocks.get(cell(booth, 0, 2, 0)));
            for (double[] step : new double[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                assertTrue(Set.of(Material.BARRIER, Material.BLACK_CONCRETE).contains(blocks.get(cell(booth, step[0], 0, step[1]))));
            }
            for (int ahead = 1; ahead <= booth.distance(); ahead++) assertNull(blocks.get(cell(booth, 0, 1, ahead)));
            for (GuideBooth.Cell at : blocks.keySet()) assertTrue(booth.contains(at.x(), at.y(), at.z()));
        }
    }

    private static GuideBooth.Cell cell(GuideBooth booth, double side, double up, double ahead) {
        double[] at = booth.from(side, up, ahead);
        return new GuideBooth.Cell((int) Math.floor(at[0]), (int) Math.floor(at[1]), (int) Math.floor(at[2]));
    }

    /** 똑바로 보고 누르면 다음, 왼쪽을 보고 누르면 이전. 판에 닿은 것과 바라보는 방향으로 고른 것이 같다 */
    @Test
    void leftIsPreviousAndTheRestIsNext() {
        GuideBooth booth = booth();
        double edge = booth.press(true)[0] - GuideBooth.PRESS_WIDTH / 2; // 북쪽을 보므로 오른쪽이 동쪽(+x)
        assertEquals(booth.press(false)[0] + GuideBooth.PRESS_WIDTH / 2, edge, 1e-6);
        assertTrue(edge < 295.5);
        double near = booth.press(true)[2] + GuideBooth.PRESS_WIDTH / 2;
        assertTrue(near < 205.5 - 0.3 && 205.5 - near < 3, "눈은 판 밖에 있고 손은 닿는다");
        assertEquals(1, booth.side(180f));
        assertEquals(1, booth.side(-180f));
        assertEquals(1, booth.side(-150f)); // 오른쪽
        assertEquals(-1, booth.side(150f)); // 왼쪽
    }

    @Test
    void offOrBroken() {
        ConfigurationSection c = new YamlConfiguration().createSection("guide", Map.of(
                "corner", List.of(0, 0, 0), "facing", "south", "size", List.of(5, 7), "block", "STONE"));
        assertThrows(IllegalArgumentException.class, () -> GuideBooth.read(c)); // 그림을 적지 않았다
        c.set("pages", List.of("a"));
        assertEquals(1, GuideBooth.read(c).pages().size());
        c.set("enabled", false);
        assertNull(GuideBooth.read(c));
    }

    @Test
    void placeToReturnToSurvivesARestart() {
        NamespacedKey key = NamespacedKey.minecraft("overworld");
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getKey" -> key;
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> 1;
                    default -> null;
                });
        Location at = new Location(world, 310.5, -34.0625, 160.25, -90.5f, 12f);
        String saved = PictureGuide.spot(at);
        Location read = PictureGuide.spot(saved, k -> k.equals(key) ? world : null);
        assertEquals(at.toVector(), read.toVector());
        assertEquals(at.getYaw(), read.getYaw());
        assertEquals(at.getPitch(), read.getPitch());
        assertNull(PictureGuide.spot(saved, k -> null)); // 없어진 월드
        assertNull(PictureGuide.spot(null, k -> world));
        assertNull(PictureGuide.spot("minecraft:overworld 1 2 x 0 0", k -> world));
    }
}
