package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SchoolQuestsIndexTest {

    @Test
    void indexedTodoAndQuestRouteMatchLinearLookupForAllShippedOffers() {
        List<SchoolQuests.Offer> offers = SchoolQuests.parse(
                TestSupport.plugin("festival-quests.yml"), PacingModelTest.ITEMS, PacingModelTest.STATIONS);
        Map<String, List<SchoolQuests.Offer>> index = SchoolQuests.indexByResult(offers);
        Map<String, List<SchoolQuests.Offer>> indexByAmount = SchoolQuests.indexByResultByAmount(offers);

        for (SchoolQuests.Offer quest : offers) {
            Map<String, Integer> partial = new HashMap<>();
            quest.cost().entrySet().stream().findFirst().ifPresent(e -> partial.put(e.getKey(), e.getValue()));
            List<Map<String, Integer>> stocks = List.of(Map.of(), partial, quest.cost());

            String team = quest.team().isEmpty() ? "WIN" : quest.team();
            for (Map<String, Integer> stock : stocks) {
                assertEquals(
                        SchoolQuests.todo(offers, quest, stock),
                        SchoolQuests.todo(indexByAmount, quest, stock),
                        "todo mismatch for " + quest.id() + " stock=" + stock);
                for (boolean knowsSecret : List.of(false, true)) {
                    assertEquals(
                            QuestRoute.next(offers, List.of(quest), quest, stock, team, knowsSecret),
                            QuestRoute.next(index, List.of(quest), quest, stock, team, knowsSecret),
                            "route mismatch for " + quest.id() + " secret=" + knowsSecret + " stock=" + stock);
                }
            }
        }
    }
}
