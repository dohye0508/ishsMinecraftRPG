package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TreasureLootTest {
    private static TreasureLoot read(String loot) throws InvalidConfigurationException {
        var cfg = new YamlConfiguration();
        cfg.loadFromString("chest:\n  stacks: [2, 4]\n  loot:\n" + loot);
        return TreasureLoot.read(cfg, "chest");
    }

    @Test
    void plannerLootLoadsAndDepthPicksTheTable() {
        var settings = new FestivalSettings(YamlConfiguration.loadConfiguration(
                Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile()));
        int surface = settings.sea.level();
        assertNotEquals(settings.treasureAt(surface), settings.treasureAt(surface - 1));
    }

    @Test
    void drawsFollowTheWeightsWithinTheStackLimits() throws Exception {
        TreasureLoot loot = read("    - {item: COAL, weight: 9}\n    - {item: DIAMOND, amount: [1, 2], weight: 1}\n");
        Random random = new Random(1);
        int total = 0, diamonds = 0;
        for (int i = 0; i < 5000; i++) {
            var drawn = loot.draw(random);
            assertTrue(drawn.size() >= 2 && drawn.size() <= 4);
            total += drawn.size();
            diamonds += (int) drawn.stream().filter(entry -> entry.item() == Material.DIAMOND).count();
        }
        assertEquals(0.1, diamonds / (double) total, 0.02);
    }

    @Test
    void mistakesAreReported() {
        for (String line : new String[] {
            "{item: DIAMONDS, weight: 1}",
            "{item: DIAMOND}",
            "{item: DIAMOND, weight: 0}",
            "{item: DIAMOND, amount: [3, 2], weight: 1}",
            "{item: POTION, potion: HEAL, weight: 1}"
        }) assertThrows(IllegalArgumentException.class, () -> read("    - " + line + "\n"), line);
    }
}
