package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerManagerAsyncTest {

    @TempDir
    Path tempDir;

    private PlayerManager manager;

    @BeforeEach
    void setUp() {
        GameplayConfig.load(TestSupport.plugin("gameplay.yml"), Logger.getLogger("player-manager-async-test"));
        manager = PlayerManager.getInstance();
        manager.resetForTesting();
        manager.setDataFolderForTesting(tempDir.toFile());
    }

    @AfterEach
    void tearDown() {
        manager.resetForTesting();
    }

    private static Player stubPlayer(UUID uuid) {
        return (Player) Proxy.newProxyInstance(
                Player.class.getClassLoader(),
                new Class<?>[]{Player.class},
                (proxy, method, args) -> {
                    if ("getUniqueId".equals(method.getName())) return uuid;
                    throw new UnsupportedOperationException("Unexpected call: " + method.getName());
                });
    }

    @Test
    void savePlayerDataWritesAtomicallyAndCoalescesBursts() {
        UUID uuid = UUID.randomUUID();
        PlayerData data = new PlayerData(uuid);
        data.setLevel(3);
        manager.savePlayerData(uuid, data);
        manager.saveAll();

        Path userdata = tempDir.resolve("userdata");
        Path file = userdata.resolve(uuid + ".yml");
        Path tmp = userdata.resolve(uuid + ".yml.tmp");
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(tmp));

        for (int level = 4; level <= 50; level++) {
            data.setLevel(level);
            data.setStr(10 + level);
            manager.savePlayerData(uuid, data);
        }

        // Immediate preload before awaiting flush must never roll back to level 3.
        manager.preloadPlayer(uuid);
        manager.loadPlayer(stubPlayer(uuid));
        PlayerData loaded = manager.getPlayerData(uuid);
        assertNotNull(loaded);
        assertEquals(50, loaded.getLevel());
        assertEquals(60, loaded.getStr());

        manager.saveAll();
        assertTrue(Files.exists(file));
        assertFalse(Files.exists(tmp));

        PlayerData reloaded = new PlayerData(uuid);
        reloaded.loadFromYaml(YamlConfiguration.loadConfiguration(file.toFile()));
        assertEquals(50, reloaded.getLevel());
        assertEquals(60, reloaded.getStr());
    }

    @Test
    void preloadAndLoadFromDiskRecoversPersistedState() {
        UUID uuid = UUID.randomUUID();
        PlayerData initial = new PlayerData(uuid);
        initial.setLevel(12);
        initial.setDex(22);
        manager.savePlayerData(uuid, initial);
        manager.saveAll();

        // Reset in-memory caches only while keeping the same temp folder.
        manager.setDataFolderForTesting(tempDir.toFile());
        manager.preloadPlayer(uuid);
        manager.loadPlayer(stubPlayer(uuid));

        PlayerData loaded = manager.getPlayerData(uuid);
        assertNotNull(loaded);
        assertEquals(12, loaded.getLevel());
        assertEquals(22, loaded.getDex());
    }
}
