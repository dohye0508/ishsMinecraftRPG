package kr.ishs.raibit.ishsMinecraftRpg.item;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

/** 설명에 재생이나 회복을 적은 소모품은 실제로 체력을 채운다 */
class HealingItemsTest {

    private static final YamlConfiguration ITEMS =
            YamlConfiguration.loadConfiguration(new File("configs/ishsMinecraftRpg/items.yml"));

    private static boolean heals(String id) {
        return ITEMS.getMapList("items." + id + ".effects").stream()
                .map(effect -> String.valueOf(effect.get("actions")))
                .anyMatch(actions -> actions.contains("REGENERATION") || actions.contains("HEAL"));
    }

    @Test
    void theJasmineTeaFromTheQuestHeals() {
        assertTrue(heals("festival_tea"));
    }

    @Test
    void drinksThatPromiseHealingHeal() {
        int checked = 0;
        for (String id : ITEMS.getConfigurationSection("items").getKeys(false)) {
            if (ITEMS.getMapList("items." + id + ".effects").isEmpty()) continue;
            if (!String.join(" ", ITEMS.getStringList("items." + id + ".lore")).contains("재생")) continue;
            assertTrue(heals(id), id);
            checked++;
        }
        assertFalse(checked == 0);
    }
}
