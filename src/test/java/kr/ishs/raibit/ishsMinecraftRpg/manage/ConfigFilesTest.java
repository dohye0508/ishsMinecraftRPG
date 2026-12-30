package kr.ishs.raibit.ishsMinecraftRpg.manage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** 정해진 설정 파일만 고치고, 잘못된 글은 쓰지 않으며, 백업으로 되돌아가는지 */
class ConfigFilesTest {
    @TempDir Path server;
    private ConfigFiles files;

    @BeforeEach
    void setUp() throws IOException {
        put("plugins/ishsMinecraftRpg/plans.yml", "a: 1\n");
        put("plugins/ishsMinecraftRpg/club-scores.yml", "a: 1\n");
        put("plugins/ishsMinecraftRpg/state/festival.yml", "a: 1\n");
        put("plugins/ishsMinecraftRpg/userdata/x.yml", "a: 1\n");
        put("plugins/floodgate/config.yml", "a: 1\n");
        put("plugins/MythicMobs/Mobs/beginners.yml", "a: 1\n");
        put("config/paper-global.yml", "a: 1\n");
        put("server.properties", "rcon.password=x\n");
        files = new ConfigFiles(server, server.resolve("plugins/ishsMinecraftRpg/state/config-backups"));
    }

    private void put(String name, String text) throws IOException {
        Path file = server.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @Test
    void onlyKnownFiles() throws IOException {
        assertEquals(Set.of("plugins/ishsMinecraftRpg/plans.yml", "plugins/MythicMobs/Mobs/beginners.yml", "config/paper-global.yml"),
                Set.copyOf(files.list()));
        for (String name : List.of("server.properties", "club-scores.yml", "../../server.properties", "plugins/ishsMinecraftRpg/state/festival.yml",
                "plugins/ishsMinecraftRpg/userdata/x.yml", "plugins/floodgate/config.yml", "plugins/BetonQuest/QuestPackages/../../floodgate/config.yml",
                "plugins\\ishsMinecraftRpg\\..\\floodgate\\config.yml", "C:/Windows/win.yml", "/etc/x.yml")) {
            assertThrows(IllegalArgumentException.class, () -> files.read(name), name);
            assertThrows(IllegalArgumentException.class, () -> files.write(name, "a: 2\n"), name);
        }
    }

    @Test
    void brokenTextIsNotWritten() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> files.write("plans.yml", "a: [1\n"));
        assertThrows(IllegalArgumentException.class, () -> files.write("plans.yml", ""));
        assertEquals("a: 1\n", files.read("plans.yml"));
        assertTrue(files.broken().isEmpty());
        put("plugins/ishsMinecraftRpg/plans.yml", "a: 'x\n");
        assertEquals(Set.of("plans.yml"), files.broken().keySet());
    }

    @Test
    void undoGoesBackAndForth() throws IOException {
        assertThrows(IllegalArgumentException.class, () -> files.undo("plans.yml"));
        files.write("plans.yml", "a: 2\n");
        files.write("plans.yml", "a: 3\n");
        files.undo("plans.yml");
        assertEquals("a: 2\n", files.read("plans.yml"));
        files.undo("plans.yml");
        assertEquals("a: 3\n", files.read("plans.yml"));
    }

    @Test
    void cancelLeavesNoBackup() throws IOException {
        files.write("plans.yml", "a: 2\n");
        files.write("plans.yml", "a: 9\n");
        files.cancel("plans.yml", false);
        assertEquals("a: 2\n", files.read("plans.yml"));
        files.undo("plans.yml");
        assertEquals("a: 1\n", files.read("plans.yml"));
    }

    @Test
    void newMobFileButNoNewPluginFile() throws IOException {
        files.write("plugins/MythicMobs/Mobs/new.yml", "a: 1\n");
        assertTrue(files.exists("plugins/MythicMobs/Mobs/new.yml"));
        files.cancel("plugins/MythicMobs/Mobs/new.yml", true);
        assertFalse(files.exists("plugins/MythicMobs/Mobs/new.yml"));
        assertThrows(IllegalArgumentException.class, () -> files.write("new.yml", "a: 1\n"));
    }

    @Test
    void windowsLineEndsStay() throws IOException {
        put("plugins/ishsMinecraftRpg/plans.yml", "a: 1\r\nb: 2\r\n");
        files.write("plans.yml", "a: 1\nb: 3\n");
        assertEquals("a: 1\r\nb: 3\r\n", files.read("plans.yml"));
    }
}
