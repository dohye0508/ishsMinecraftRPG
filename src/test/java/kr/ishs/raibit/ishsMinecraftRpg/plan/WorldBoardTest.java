package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** plans.yml 의 board: 그림과 크기가 맞고, 액자와 벽이 맞는 자리에 놓이는지 */
class WorldBoardTest {

    private static WorldBoard.Settings settings() {
        return WorldBoard.read(TestSupport.plugin("plans.yml").getConfigurationSection("board"));
    }

    @Test
    void pictureFitsTheBoard() throws Exception {
        byte[] pixels = WorldBoard.picture(path -> Files.newInputStream(Path.of("configs", "ishsMinecraftRpg").resolve(path)), settings());
        assertEquals(12 * 9 * 128 * 128, pixels.length);
        for (byte b : pixels) assertNotEquals(0, b); // 투명한 곳이 없다
    }

    /** 서쪽을 보는 게시판은 동쪽을 보고 읽으므로 왼쪽이 북쪽이고, 벽은 동쪽 한 칸 뒤 */
    @Test
    void framesRunLeftToRightForTheReader() {
        WorldBoard.Settings s = settings();
        assertEquals(BlockFace.WEST, s.face());
        assertArrayEquals(new int[]{330, -25, 156}, s.frame(0, 0));
        assertArrayEquals(new int[]{330, -33, 167}, s.frame(11, 8));
        assertArrayEquals(new int[]{331, -34, 168}, s.wall(12, 9)); // 테두리 맨 아래가 땅에 닿는다
    }

    @Test
    void offOrBroken() {
        YamlConfiguration c = new YamlConfiguration();
        assertNull(WorldBoard.read(null));
        assertThrows(IllegalArgumentException.class, () -> WorldBoard.read(c));
        c.set("enabled", false);
        assertNull(WorldBoard.read(c));
    }
}
