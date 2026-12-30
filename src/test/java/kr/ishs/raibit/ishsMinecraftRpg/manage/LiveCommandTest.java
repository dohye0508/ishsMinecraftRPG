package kr.ishs.raibit.ishsMinecraftRpg.manage;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** live-commands.yml 을 읽고, 플레이어가 적은 값이 콘솔 명령어를 바꾸지 못하는지 */
class LiveCommandTest {

    private static LiveCommand read(String yaml) throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(yaml);
        return LiveCommand.read("상점", c);
    }

    @Test
    void readsAndFills() throws Exception {
        LiveCommand c = read("""
                aliases: [Shop]
                permission: everyone
                run:
                  - "message: &a{player} {1}: 좋아요"
                  - "console: /give {player} bread {2}"
                """);
        assertTrue(c.forEveryone());
        assertEquals("shop", c.aliases().getFirst());
        assertEquals(2, c.needs());
        assertEquals("/상점 <값1> <값2>", c.usage());
        assertEquals("give {player} bread {2}", c.steps().get(1).text());
        assertEquals("give 철수 bread 3", LiveCommand.fill(c.steps().get(1).text(), "철수", new String[]{"$1", "3"}));
        assertEquals("$1 3 {player}", LiveCommand.fill("{args}", "x", new String[]{"$1", "3", "{player}"}));
    }

    @Test
    void onlyOperatorsUnlessSaid() throws Exception {
        LiveCommand c = read("run: ['broadcast: 안녕']");
        assertEquals(LiveCommand.OP, c.permission());
        assertFalse(c.playerOnly());
        assertTrue(read("run: ['player: 지도']").playerOnly());
    }

    @Test
    void playersCannotSmuggleSelectors() throws Exception {
        LiveCommand console = read("run: ['console: give {1} bread']");
        for (String bad : new String[]{"@a", "x[y]", "{a:1}", "\"a\"", "a;b", "/op"}) assertEquals(bad, console.unsafe(new String[]{"ok", bad}));
        assertNull(console.unsafe(new String[]{".홍길동_1", "-3.5", "minecraft:bread"}));
        assertNull(read("run: ['broadcast: {args}']").unsafe(new String[]{"@a", "안녕!"})); // 글로만 쓰인다
    }

    @Test
    void mistakesAreExplained() {
        assertThrows(IllegalArgumentException.class, () -> read("description: x"));
        assertThrows(IllegalArgumentException.class, () -> read("run: ['op {player}']"));
        assertThrows(IllegalArgumentException.class, () -> read("run: ['console:']"));
        assertThrows(IllegalArgumentException.class, () -> LiveCommand.read("띄어 쓰기", new YamlConfiguration()));
    }

    @Test
    void shippedCommandsAreReadable() {
        var commands = TestSupport.plugin("live-commands.yml").getConfigurationSection("commands");
        assertNotNull(commands);
        for (String name : commands.getKeys(false)) assertDoesNotThrow(() -> LiveCommand.read(name, commands.getConfigurationSection(name)), name);
    }
}
