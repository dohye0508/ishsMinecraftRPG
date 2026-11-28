package kr.ishs.raibit.ishsMinecraftRpg.item;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

class CustomItemsReloadTest {
    @Test
    void rejectedRecipeCatalogKeepsTheLastPlayableItems() {
        var previous = new YamlConfiguration();
        previous.set("items.win_can.material", "IRON_NUGGET");
        var incoming = new YamlConfiguration();
        incoming.set("items.win_blackhole.material", "ENDER_PEARL");
        try {
            CustomItems.load(previous);
            assertThrows(
                    IllegalArgumentException.class,
                    () ->
                            CustomItems.load(
                                    incoming,
                                    ids -> {
                                        assertEquals(Set.of("win_blackhole"), ids);
                                        throw new IllegalArgumentException("Missing win_can");
                                    }));
            assertEquals(List.of("win_can"), CustomItems.getIds());
            CustomItems.load(incoming);
            assertEquals(List.of("win_blackhole"), CustomItems.getIds());
        } finally {
            CustomItems.load(new YamlConfiguration());
        }
    }
}
