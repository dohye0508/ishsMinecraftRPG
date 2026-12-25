package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class FestivalSeaTest {
    private static YamlConfiguration planner() {
        return YamlConfiguration.loadConfiguration(
                Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile());
    }

    @Test
    void theSixBasesMirrorEachOtherAroundTheIslandAndStandInTheSea() {
        FestivalSettings s = new FestivalSettings(planner());
        var island = s.island;
        assertNotNull(island);
        assertNotNull(s.sea);
        Set<String> core = new HashSet<>();
        for (var base : s.bases.values()) {
            var c = base.core();
            var column = FestivalSeabed.column(s, c.x(), c.z());
            assertEquals(FestivalSeabed.Kind.SEA, column.kind());
            assertEquals(s.sea.depth(), column.depth(), "flat under the island");
            assertTrue(column.above().isEmpty(), "bare under the island");
            assertEquals(s.sea.level() + 2, c.y());
            core.add((c.x() - island.centerX()) + "," + (c.z() - island.centerZ()));
        }
        for (String at : core) {
            String[] v = at.split(",");
            int dx = Integer.parseInt(v[0]), dz = Integer.parseInt(v[1]);
            assertTrue(core.contains(-dx + "," + dz), "mirrored left to right: " + at);
            assertTrue(core.contains(dx + "," + -dz), "mirrored top to bottom: " + at);
        }
    }

    @Test
    void theSeaIsDeepAwayFromTheShoreAndNothingOnTheFloorSticksOut() {
        FestivalSettings s = new FestivalSettings(planner());
        var area = s.sea.area();
        int sea = 0, open = 0, kelp = 0, grass = 0, coral = 0, magma = 0;
        for (int x = area.minX(); x <= area.maxX(); x++)
            for (int z = area.minZ(); z <= area.maxZ(); z++) {
                var column = FestivalSeabed.column(s, x, z);
                boolean rim = x == area.minX() || x == area.maxX() || z == area.minZ() || z == area.maxZ();
                assertEquals(rim, column.kind() == FestivalSeabed.Kind.RIM);
                if (!rim) assertEquals(s.island.contains(x, z), column.kind() == FestivalSeabed.Kind.LAND);
                if (column.kind() != FestivalSeabed.Kind.SEA) continue;
                sea++;
                assertTrue(column.depth() >= 1 && column.depth() <= FestivalSeabed.deepest(s), x + "," + z);
                boolean vent = column.ground().equals(FestivalSeabed.MAGMA);
                assertTrue(column.above().size() <= column.depth(), "nothing sticks out of the water at " + x + "," + z);
                if (!column.above().isEmpty() && column.above().get(0).contains("kelp"))
                    assertTrue(column.above().size() < column.depth(), "water over the kelp at " + x + "," + z);
                if (FestivalSeabed.shore(s.island, x, z) > 20) {
                    open++;
                    assertTrue(column.depth() >= 8, "at least 8 deep away from the shore, at " + x + "," + z);
                } else assertNotEquals(FestivalSeabed.MAGMA, column.ground(), "no magma by the shore");
                if (vent) magma++;
                if (column.above().isEmpty()) continue;
                String first = column.above().get(0);
                if (first.contains("kelp")) kelp++;
                else if (first.contains("seagrass")) grass++;
                else if (first.contains("coral")) coral++;
            }
        // Patches, not a carpet: each kind is there, none takes over.
        assertTrue(open > sea * .8);
        assertTrue(kelp > sea * .01 && kelp < sea * .15, "kelp " + kelp + " of " + sea);
        assertTrue(grass > sea * .03 && grass < sea * .3, "seagrass " + grass + " of " + sea);
        assertTrue(coral > 300, "coral " + coral);
        assertTrue(magma >= 20 && magma < sea * .005, "magma " + magma);
        assertEquals(FestivalSeabed.Kind.OUTSIDE, FestivalSeabed.column(s, area.maxX() + 1, 0).kind());
    }

    @Test
    void everyBaseIslandHasItsBeaconPlazaAndASafeHome() {
        FestivalSettings s = new FestivalSettings(planner());
        for (var entry : s.bases.entrySet()) {
            var base = entry.getValue();
            var c = base.core();
            Map<FestivalIsland.Offset, String> plan =
                    FestivalIsland.plan(
                            entry.getKey(),
                            base.color().name(),
                            s.island.centerX() - c.x(),
                            s.island.centerZ() - c.z(),
                            s.sea.depth());
            String dye = base.color().name().replace("_CONCRETE", "").toLowerCase();
            assertEquals("minecraft:beacon", plan.get(new FestivalIsland.Offset(0, 0, 0)));
            assertEquals("minecraft:" + dye + "_stained_glass", plan.get(new FestivalIsland.Offset(0, 1, 0)));
            // A full iron base, and nothing but the glass over the beacon, or it shines no beam.
            for (int x = -1; x <= 1; x++)
                for (int z = -1; z <= 1; z++)
                    assertEquals("minecraft:iron_block", plan.get(new FestivalIsland.Offset(x, -1, z)));
            for (int y = 2; y < 12; y++) assertNull(plan.get(new FestivalIsland.Offset(0, y, 0)));
            // Players arrive at home: solid ground, two blocks of air.
            int hx = base.home().x() - c.x(), hz = base.home().z() - c.z();
            assertEquals(c.y(), base.home().y());
            assertNotNull(plan.get(new FestivalIsland.Offset(hx, -1, hz)));
            assertNull(plan.get(new FestivalIsland.Offset(hx, 0, hz)));
            assertNull(plan.get(new FestivalIsland.Offset(hx, 1, hz)));
            assertTrue(plan.containsValue("minecraft:" + base.color().name().toLowerCase()), "club colour on the plaza");
            assertTrue(plan.values().stream().anyMatch(v -> v.startsWith("minecraft:" + dye + "_banner")), "banners");
            assertTrue(plan.containsValue("minecraft:spruce_planks"), "a jetty");
            for (var at : plan.keySet()) {
                assertTrue(Math.abs(at.x()) <= FestivalIsland.REACH && Math.abs(at.z()) <= FestivalIsland.REACH);
                assertTrue(at.y() > -2 - s.sea.depth(), "nothing replaces the sea floor");
                assertTrue(
                        Math.hypot(at.x(), at.z()) <= FestivalSeabed.ISLAND_REACH,
                        "inside the flat, bare part of the sea floor");
            }
            // Under the water line only rock, sand and sea plants.
            plan.forEach(
                    (at, block) -> {
                        if (at.y() <= -2 && (block.contains("seagrass") || block.contains("coral[") || block.contains("pickle")))
                            assertNull(plan.get(new FestivalIsland.Offset(at.x(), at.y() + 1, at.z())), "water over " + block);
                    });
        }
    }

    @Test
    void seaAndIslandSettingsAreChecked() {
        YamlConfiguration cfg = planner();
        cfg.set("sea.area", List.of(0, 0, 100, 100));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(cfg))
                .getMessage().contains("sea.area"));

        YamlConfiguration onLand = planner();
        onLand.set("bases.TNT.core", List.of(450, -44, 300));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(onLand))
                .getMessage().contains("본섬"));

        YamlConfiguration high = planner();
        high.set("bases.TNT.core", List.of(596, -30, 197));
        assertTrue(assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(high))
                .getMessage().contains("수면"));

        YamlConfiguration plain = planner();
        plain.set("island", null);
        plain.set("sea", null);
        FestivalSettings s = new FestivalSettings(plain);
        assertNull(s.island);
        assertNull(s.sea);
    }
}
