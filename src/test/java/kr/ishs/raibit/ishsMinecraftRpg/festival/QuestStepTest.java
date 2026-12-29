package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.*;

/** Steps of a legend quest wait until the player has accepted that quest. */
class QuestStepTest {
    private static final Path CONFIG = Path.of("configs", "ishsMinecraftRpg");

    private static YamlConfiguration yaml(String file) {
        return YamlConfiguration.loadConfiguration(CONFIG.resolve(file).toFile());
    }

    private static List<SchoolQuests.Offer> offers(YamlConfiguration quests) {
        return SchoolQuests.parse(
                quests,
                yaml("items.yml").getConfigurationSection("items").getKeys(false),
                yaml("npcs.yml").getConfigurationSection("npcs").getKeys(false));
    }

    private static SchoolQuests.Offer offer(List<SchoolQuests.Offer> offers, String id) {
        return offers.stream().filter(o -> o.id().equals(id)).findFirst().orElseThrow();
    }

    @Test
    void signaturesWaitForTheStudentPresident() {
        var offers = offers(yaml("festival-quests.yml"));
        for (int i = 1; i <= 5; i++) {
            var sign = offer(offers, "student_" + i + "_sign");
            assertFalse(sign.unlocked(Set.of()), sign.id());
            assertFalse(sign.unlocked(Set.of("hose_shard")), sign.id());
            assertTrue(sign.unlocked(Set.of("bongchang_spear_piece")), sign.id());
        }
        assertTrue(offer(offers, "festival_tea").unlocked(Set.of()));
    }

    @Test
    void everyStepOfALegendPieceWaitsForItsQuestAndThatQuestStartsAtItsNpc() {
        var offers = offers(yaml("festival-quests.yml"));
        Map<String, String> starters = Map.of(
                "changbong_club_piece", "ramen_student",
                "bongchang_spear_piece", "kim_gyuwon",
                "hose_shard", "wet_student",
                "ahn_wisdom", "rne_student",
                "park_wisdom", "park_yunho");
        starters.forEach((id, npc) -> {
            var quest = offer(offers, id);
            assertTrue(SchoolQuests.startsAt(offers, quest, npc), id);
            Deque<String> todo = new ArrayDeque<>(quest.cost().keySet());
            int steps = 0;
            while (!todo.isEmpty()) {
                String need = todo.pop();
                for (var step : offers) {
                    if (!step.result().equals(need)) continue;
                    assertEquals(id, step.after(), step.id());
                    todo.addAll(step.cost().keySet());
                    steps++;
                }
            }
            assertTrue(steps > 0, id);
        });
        // The NPC who only receives the finished goods does not start the quest.
        assertFalse(SchoolQuests.startsAt(offers, offer(offers, "hose_shard"), "park_yeonggwon"));
        assertFalse(SchoolQuests.startsAt(offers, offer(offers, "pond_shard"), "park_serin"));
    }

    @Test
    void afterMustNameAQuestPlayersCanAccept() {
        for (String bad : List.of("nothing", "student_1_sign", "student_2_sign", "win_can")) {
            var quests = yaml("festival-quests.yml");
            quests.set("quests.student_1_sign.after", bad);
            var error = assertThrows(IllegalArgumentException.class, () -> offers(quests), bad);
            assertTrue(error.getMessage().contains("student_1_sign"), error.getMessage());
        }
        var quests = yaml("festival-quests.yml");
        quests.set("quests.student_1_sign.after", "ahn_wisdom");
        var error = assertThrows(IllegalArgumentException.class, () -> offers(quests));
        assertTrue(error.getMessage().contains("secret"), error.getMessage());
    }
}
