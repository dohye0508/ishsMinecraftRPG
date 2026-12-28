package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FestivalDropRuleTest {

    @Test
    void resourceDropsIncludeCompressedMineralBlocksAndNuggets() {
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        for (Material m : new Material[]{
                Material.COAL_BLOCK, Material.RAW_IRON_BLOCK, Material.IRON_BLOCK, Material.IRON_NUGGET,
                Material.RAW_GOLD_BLOCK, Material.GOLD_BLOCK, Material.GOLD_NUGGET,
                Material.RAW_COPPER_BLOCK, Material.COPPER_BLOCK,
                Material.DIAMOND_BLOCK, Material.EMERALD_BLOCK,
                Material.LAPIS_BLOCK, Material.REDSTONE_BLOCK, Material.QUARTZ_BLOCK
        }) {
            assertTrue(settings.drops.contains(m), "Missing resource-drops entry: " + m);
        }
    }

    @Test
    void droppableResourceAllowsVanillaRegardlessOfMetaAndProtectsCustomItems() {
        Set<Material> drops = Set.of(Material.DIAMOND, Material.IRON_BLOCK);
        assertTrue(FestivalRules.isDroppableResource(Material.DIAMOND, false, drops));
        assertTrue(FestivalRules.isDroppableResource(Material.IRON_BLOCK, false, drops));
        assertFalse(FestivalRules.isDroppableResource(Material.DIAMOND, true, drops));
        assertFalse(FestivalRules.isDroppableResource(Material.IRON_SWORD, false, drops));
        assertFalse(FestivalRules.isDroppableResource(null, false, drops));
    }
}
