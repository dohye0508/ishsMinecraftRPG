package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** quasar-world 는 따로 빌드하므로, 그 코드가 기대하는 설정과 메서드가 이 플러그인에 그대로 있는지 확인한다. */
class QuasarHookTest {

    private static World world(String key) {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class},
                (proxy, method, args) -> method.getName().equals("getKey") ? NamespacedKey.fromString(key) : null);
    }

    @Test
    void onlyTheSpaceWorldIsLeftToTheOtherPlugin() {
        assertTrue(FestivalGame.isQuasar(world("quasarworld:quasar_universe")));
        assertFalse(FestivalGame.isQuasar(world("minecraft:overworld")));
        assertFalse(FestivalGame.isQuasar(world("ishsrpg:baegunsan")));
        assertFalse(FestivalGame.isQuasar(null));
    }

    @Test
    void methodsTheOtherPluginCallsArePublic() throws Exception {
        assertTrue(Modifier.isPublic(SchoolQuests.class
                .getMethod("quasarExchange", Player.class, boolean.class, boolean.class).getModifiers()));
        SchoolQuests.class.getMethod("handOver", java.util.Set.class);
        FestivalGame.class.getMethod("playing", Player.class);
        FestivalGame.class.getMethod("travelLocked", Player.class);
        FestivalGame.class.getField("quests");
        FestivalGame.class.getField("match");
    }

    @Test
    void questCostsMatchTheOnesWrittenInTheOtherPlugin() {
        YamlConfiguration quests = TestSupport.plugin("festival-quests.yml");
        assertEquals("baek_jihun", quests.getString("quests.quasar_bucket.npc"));
        assertEquals(Map.of("WATER_BUCKET", 1), quests.getConfigurationSection("quests.quasar_bucket.cost").getValues(false));
        assertEquals("jeong_doyun", quests.getString("quests.quasar_lens.npc"));
        assertEquals(Map.of("GLASS", 3, "WATER_BOTTLE", 1, "PAPER", 1),
                quests.getConfigurationSection("quests.quasar_lens.cost").getValues(false));
    }

    @Test
    void bothNpcsStandInsideTheLab() {
        YamlConfiguration npcs = TestSupport.plugin("npcs.yml");
        for (String id : List.of("baek_jihun", "jeong_doyun")) {
            double x = npcs.getDouble("npcs." + id + ".location.x") + npcs.getDouble("offset.x");
            double y = npcs.getDouble("npcs." + id + ".location.y") + npcs.getDouble("offset.y");
            double z = npcs.getDouble("npcs." + id + ".location.z") + npcs.getDouble("offset.z");
            assertTrue(x >= 272 && x < 289 && y == -29 && z >= 106 && z < 113, id + " " + x + " " + y + " " + z);
        }
    }

    @Test
    void hiddenAchievementsAreDefined() throws Exception {
        YamlConfiguration achievements = TestSupport.plugin("achievements.yml");
        String rewards = Files.readString(Path.of("quasar-world/src/quasar/RainRewards.java"), StandardCharsets.UTF_8);
        for (String id : List.of("quasar_horizon", "quasar_fall", "quasar_bucket")) {
            assertTrue(rewards.contains("\"" + id + "\""), id);
            assertFalse(achievements.getBoolean("achievements." + id + ".show-in-gui", true), id);
        }
    }
}
