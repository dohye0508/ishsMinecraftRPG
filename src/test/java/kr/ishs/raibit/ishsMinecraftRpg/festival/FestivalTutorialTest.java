package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalTutorial.Step.*;
import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.junit.jupiter.api.Test;

import java.util.*;

class FestivalTutorialTest {
    private final List<SchoolQuests.Offer> offers = SchoolQuests.parse(
            TestSupport.plugin("festival-quests.yml"), PacingModelTest.ITEMS, PacingModelTest.STATIONS);
    private final FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));

    private FestivalTutorial.Hint next(String team, Map<String, Integer> stock) {
        return FestivalTutorial.next(team, offers, settings, stock, o -> null);
    }

    @Test
    void allClubsStartWithAnNpcAndCanFollowEitherRecipe() {
        for (String team : FestivalMatch.TEAMS) {
            var start = next(team, Map.of());
            assertEquals(GATHER, start.step(), team);
            assertFalse(start.offer().station().isEmpty(), team);
            assertTrue(start.offer().assignedTo(team));
            for (var offer : offers) {
                if (!offer.assignedTo(team) || !settings.weapons.containsKey(offer.result())) continue;
                var exchange = next(team, offer.cost());
                assertEquals(EXCHANGE, exchange.step(), offer.id());
                assertEquals(offer, exchange.offer());
                assertEquals(ATTACK, next(team, Map.of(offer.result(), 1)).step(), offer.id());
            }
        }
    }

    @Test
    void availableExchangeWinsWhenBothRecipesAreReady() {
        Map<String, Integer> stock = Map.of("IRON_NUGGET", 10, "SUGAR", 3, "APPLE", 1, "FURNACE", 1);
        var hint = FestivalTutorial.next("LOGIC", offers, settings, stock,
                o -> o.id().equals("logic_chip") ? SchoolSupply.Block.TEAM_COOLDOWN : null);
        assertEquals(EXCHANGE, hint.step());
        assertEquals("logic_pi", hint.offer().id());
    }

    @Test
    void cooldownChangesTheHintEvenWhenOnlyOneRecipeIsReady() {
        var stock = Map.of("IRON_NUGGET", 10);
        var ready = next("LOGIC", stock);
        var waiting = FestivalTutorial.next("LOGIC", offers, settings, stock, o -> SchoolSupply.Block.TEAM_COOLDOWN);
        assertEquals(ready.offer(), waiting.offer());
        assertNotEquals(ready, waiting);
        assertEquals(SchoolSupply.Block.TEAM_COOLDOWN, waiting.block());
    }

    @Test
    void partialStackOrAnotherClubsWeaponDoesNotAdvanceTheGuide() {
        assertEquals(GATHER, next("TNT", Map.of("FEATHER", 2, "win_can", 1)).step());
        assertEquals(EXCHANGE, next("TNT", Map.of("FEATHER", 3)).step());
        String legend = settings.legendary.iterator().next();
        assertEquals(ATTACK, next("TNT", Map.of(legend, 1)).step());
    }
}
