package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.junit.jupiter.api.Test;

import java.util.*;

/** The one line under each quest at the right of the screen follows what the player carries. */
class QuestSidebarTest {
    private static final List<SchoolQuests.Offer> OFFERS = SchoolQuests.parse(
            TestSupport.plugin("festival-quests.yml"),
            TestSupport.plugin("items.yml").getConfigurationSection("items").getKeys(false),
            TestSupport.plugin("npcs.yml").getConfigurationSection("npcs").getKeys(false));

    private static void next(String quest, Map<String, Integer> carried, Set<String> visit, Map<String, Integer> gather) {
        var offer = OFFERS.stream().filter(o -> o.id().equals(quest)).findFirst().orElseThrow();
        var todo = SchoolQuests.todo(OFFERS, offer, carried);
        assertEquals(visit, todo.visit(), quest + " " + carried);
        if (visit.isEmpty()) assertEquals(gather, todo.gather(), quest + " " + carried);
    }

    @Test
    void ramenLeadsFromTheAppleToTheVicePrincipal() {
        String ramen = "changbong_club_piece";
        next(ramen, Map.of(), Set.of(), Map.of("APPLE", 1, "WATER_BUCKET", 1));
        next(ramen, Map.of("APPLE", 1), Set.of("monkey"), Map.of());
        next(ramen, Map.of("mystery_ramen_bag", 1), Set.of(), Map.of("WATER_BUCKET", 1));
        next(ramen, Map.of("mystery_ramen_bag", 1, "WATER_BUCKET", 1), Set.of("ramen_student"), Map.of());
        next(ramen, Map.of("tasty_ramen", 1), Set.of("vice_principal"), Map.of());
    }

    @Test
    void severalNpcsAreListedUntilEachHasGivenTheirPart() {
        String sign = "bongchang_spear_piece";
        next(sign, Map.of(), Set.of("student_1", "student_2", "student_3", "student_4", "student_5"), Map.of());
        next(sign, Map.of("student_1_sign", 1, "student_2_sign", 1, "student_3_sign", 1, "student_4_sign", 1),
                Set.of("student_5"), Map.of());
        next(sign, Map.of("student_1_sign", 1, "student_2_sign", 1, "student_3_sign", 1, "student_4_sign", 1,
                "student_5_sign", 1), Set.of("kim_gyuwon"), Map.of());
        next("ahn_wisdom", Map.of("junwoo_apology", 1), Set.of(), Map.of("PAPER", 2));
        next("ahn_wisdom", Map.of("junwoo_apology", 1, "PAPER", 1), Set.of("park_chaewon", "jo_yongeun"), Map.of());
    }

    @Test
    void clubQuestsNameOnlyWhatIsStillMissing() {
        next("plu_rocket", Map.of("FLINT", 1), Set.of(), Map.of("GUNPOWDER", 1, "IRON_INGOT", 1));
        next("logic_chip", Map.of("IRON_NUGGET", 4), Set.of(), Map.of("IRON_NUGGET", 10));
        next("win_blackhole", Map.of(), Set.of(), Map.of("WHITE_WOOL", 3));
        next("win_blackhole", Map.of("BLACK_WOOL", 1, "hanbi_shard", 5), Set.of("jeong_taeung", "jeon_songhyeon"), Map.of());
        // The crafting table has no NPC, so its name is empty.
        next("win_blackhole", Map.of("hanbi_shard", 1, "taeung_shard", 1, "songhyeon_shard", 1), Set.of(""), Map.of());
    }

    @Test
    void everyDialogueQuestIsShownWhileItRuns() {
        var betonQuest = TestSupport.betonQuestPackage().getConfigurationSection("objectives").getKeys(false);
        var names = TestSupport.plugin("config.yml").getConfigurationSection("quests").getKeys(false);
        Set<String> shown = new TreeSet<>();
        for (var offer : OFFERS) {
            if (offer.objective().isEmpty()) continue;
            assertTrue(betonQuest.contains(offer.objective()), offer.id() + ": " + offer.objective());
            assertTrue(shown.add(offer.objective()), offer.objective());
        }
        Set<String> dialogue = new TreeSet<>(names);
        dialogue.removeIf(id -> id.endsWith("_quest_obj"));
        assertEquals(dialogue, shown);
    }

    @Test
    void longTitlesAreCutShort() {
        assertEquals("라면 유인 대작전!", SchoolQuests.shorten("라면 유인 대작전!"));
        assertEquals("독립운동가 이봉창의…", SchoolQuests.shorten("독립운동가 이봉창의 의지를 이어 받아..."));
        assertEquals("아니 아침마다 계속…", SchoolQuests.shorten("아니 아침마다 계속 물을 뿌려..."));
        for (var offer : OFFERS) assertTrue(SchoolQuests.shorten(offer.title()).length() <= 13, offer.title());
    }
}
