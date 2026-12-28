package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

class LibrarySecretTest {
    private static final Path CONFIG = Path.of("configs", "ishsMinecraftRpg");

    private static YamlConfiguration festival() {
        return YamlConfiguration.loadConfiguration(CONFIG.resolve("festival.yml").toFile());
    }

    private static YamlConfiguration yaml(String file) {
        return YamlConfiguration.loadConfiguration(CONFIG.resolve(file).toFile());
    }

    private static List<SchoolQuests.Offer> offers(YamlConfiguration quests) {
        return SchoolQuests.parse(
                quests,
                yaml("items.yml").getConfigurationSection("items").getKeys(false),
                yaml("npcs.yml").getConfigurationSection("npcs").getKeys(false));
    }

    private static Set<String> results(List<SchoolQuests.Offer> offers) {
        Set<String> ids = new TreeSet<>();
        for (var offer : offers) ids.add(offer.result());
        return ids;
    }

    @Test
    void onlyTheWisdomChainIsSecret() {
        var secret = offers(yaml("festival-quests.yml")).stream().filter(SchoolQuests.Offer::secret).toList();
        assertEquals(
                Set.of("ahn_wisdom", "park_wisdom", "legend_wisdom",
                        "junwoo_apology", "chaewon_apology", "yongeun_apology", "forbidden_photo"),
                results(secret));
    }

    @Test
    void secretFlagMustBeTrueOrFalse() {
        var quests = yaml("festival-quests.yml");
        quests.set("quests.ahn_wisdom.secret", "yes");
        var error = assertThrows(IllegalArgumentException.class, () -> offers(quests));
        assertTrue(error.getMessage().contains("secret"), error.getMessage());
        assertTrue(error.getMessage().contains("ahn_wisdom"), error.getMessage());
    }

    @Test
    void publicRecipeCannotUseASecretReward() {
        var quests = yaml("festival-quests.yml");
        quests.set("quests.legend_wisdom.secret", null);
        var error = assertThrows(IllegalArgumentException.class, () -> offers(quests));
        assertTrue(error.getMessage().contains("legend_wisdom"), error.getMessage());
    }

    @Test
    void lockedPlayersSeeNoWisdomQuestsAndTheLibrarianStillOffersTheOtherLegends() {
        var offers = offers(yaml("festival-quests.yml"));
        for (String teacher : List.of("ahn_jihye", "park_jihye", "rne_student", "park_yunho")) {
            // Empty only because of the secret: show() sends the locked line instead of a menu.
            assertTrue(SchoolQuests.visible(offers, teacher, "WIN", false).isEmpty(), teacher);
            assertFalse(SchoolQuests.visible(offers, teacher, "WIN", true).isEmpty(), teacher);
        }
        assertEquals(
                Set.of("legend_changbong", "legend_park"),
                results(SchoolQuests.visible(offers, "festival_librarian", "TNT", false)));
        assertEquals(
                Set.of("legend_changbong", "legend_park", "legend_wisdom"),
                results(SchoolQuests.visible(offers, "festival_librarian", "TNT", true)));
    }

    @Test
    void secretGatingKeepsTeamFiltering() {
        var offers = offers(yaml("festival-quests.yml"));
        for (boolean knows : List.of(false, true)) {
            assertEquals(
                    Set.of("hanbi_shard"),
                    results(SchoolQuests.visible(offers, "jo_hanbi", "WIN", knows)));
            // Another team's club NPC is empty either way, which is not a secret brush-off.
            assertTrue(SchoolQuests.visible(offers, "jo_hanbi", "TNT", true).isEmpty());
        }
        assertEquals(
                results(SchoolQuests.visible(offers, "principal", "LOGIC", true)),
                results(SchoolQuests.visible(offers, "principal", "LOGIC", false)));
    }

    @Test
    void realConfigUnlocksWithAnAppleAndTellsTheStory() {
        var secret = new FestivalSettings(festival()).librarySecret;
        assertNotNull(secret);
        assertEquals("APPLE", secret.item());
        assertTrue(secret.consume());
        assertFalse(secret.title().isBlank());
        assertFalse(secret.reveal().isEmpty());
        assertFalse(secret.locked().isBlank());
        assertTrue(secret.locked().contains("{npc}"));
    }

    @Test
    void missingSectionTurnsTheSecretOffEvenWithBundledDefaults() {
        var config = festival();
        config.set("library-secret", null);
        assertNull(new FestivalSettings(config).librarySecret);
        // The server's loadYaml adds the bundled festival.yml as defaults; those must not revive it.
        config.setDefaults(festival());
        assertNull(new FestivalSettings(config).librarySecret);
    }

    @Test
    void optionalKeysFallBackAndASingleLineStoryIsAccepted() {
        var config = festival();
        for (String key : List.of("item", "consume", "title", "subtitle"))
            config.set("library-secret." + key, null);
        config.set("library-secret.reveal", "한 줄 이야기");
        var secret = new FestivalSettings(config).librarySecret;
        assertEquals("APPLE", secret.item());
        assertTrue(secret.consume());
        assertEquals("", secret.title());
        assertEquals("", secret.subtitle());
        assertEquals(List.of("한 줄 이야기"), secret.reveal());
    }

    @Test
    void itemCanBeAnotherMaterialOrAnRpgItemIdAndConsumeCanBeOff() {
        var config = festival();
        config.set("library-secret.item", "GOLDEN_APPLE");
        config.set("library-secret.consume", false);
        var secret = new FestivalSettings(config).librarySecret;
        assertEquals("GOLDEN_APPLE", secret.item());
        assertFalse(secret.consume());
        config.set("library-secret.item", "festival_youth");
        assertEquals("festival_youth", new FestivalSettings(config).librarySecret.item());
    }

    @Test
    void malformedSecretIsRejectedForTheRightReason() {
        List<Map.Entry<String, Consumer<YamlConfiguration>>> cases =
                List.of(
                        Map.entry("library-secret 는", c -> c.set("library-secret", List.of("APPLE"))),
                        Map.entry("library-secret.item", c -> c.set("library-secret.item", "AIR")),
                        Map.entry("library-secret.item", c -> c.set("library-secret.item", "APLE")),
                        Map.entry("library-secret.item", c -> c.set("library-secret.item", "Apple")),
                        Map.entry("library-secret.consume", c -> c.set("library-secret.consume", "yes")),
                        Map.entry("library-secret.reveal 에", c -> c.set("library-secret.reveal", List.of())),
                        Map.entry("library-secret.reveal 에", c -> c.set("library-secret.reveal", null)),
                        Map.entry(
                                "library-secret.reveal 의",
                                c -> c.set("library-secret.reveal", List.of(Map.of("사과", "도둑")))),
                        Map.entry("library-secret.locked", c -> c.set("library-secret.locked", " ")));
        for (var entry : cases) {
            String message = entry.getKey();
            var config = festival();
            entry.getValue().accept(config);
            var error = assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(config), message);
            assertTrue(error.getMessage().contains(message), message + " / " + error.getMessage());
        }
    }

    @Test
    void theSecretIsForgottenWhenANewRoundStarts() {
        java.util.Map<Object, Object> stored = new java.util.HashMap<>();
        var key = new org.bukkit.NamespacedKey("test", "library_secret");
        var data = (org.bukkit.persistence.PersistentDataContainer) java.lang.reflect.Proxy.newProxyInstance(
                getClass().getClassLoader(),
                new Class<?>[] {org.bukkit.persistence.PersistentDataContainer.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "has" -> stored.containsKey(args[0]);
                    case "get" -> stored.get(args[0]);
                    default -> throw new UnsupportedOperationException(method.getName());
                });
        assertFalse(SchoolQuests.learnedIn(data, key, 1));
        stored.put(key, 1);
        assertTrue(SchoolQuests.learnedIn(data, key, 1));
        assertFalse(SchoolQuests.learnedIn(data, key, 2), "리허설에서 알아낸 비밀이 다음 경기로 이어지지 않는다");
    }
}
