package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;

class FestivalMatchTest {
    @TempDir Path dir;

    @Test
    void finalLifeSurvivesRestartAndOneWinnerIsPersisted() throws Exception {
        Path file = dir.resolve("state/festival.yml");
        UUID win = UUID.randomUUID(), tnt = UUID.randomUUID();
        FestivalMatch m = new FestivalMatch(file);
        assertTrue(m.start(100, Map.of(win, "WIN", tnt, "TNT")));
        assertFalse(m.start(100, Map.of()));
        assertFalse(m.attack(win, "WIN", 20));
        assertFalse(m.death(win));
        for (String empty : List.of("QUASAR", "PLUTONIUM", "LOGIC", "LOTTOL"))
            assertTrue(m.attack(win, empty, Integer.MAX_VALUE));
        for (int i = 0; i < 5; i++) assertTrue(m.attack(win, "TNT", 20));
        assertFalse(m.attack(win, "TNT", 20));
        assertEquals("WIN", m.conqueredBy("TNT"));
        assertFalse(m.enroll(UUID.randomUUID(), "TNT"));
        assertFalse(m.enroll(tnt, "WIN"));
        m = new FestivalMatch(file);
        m.load();
        assertTrue(m.playing(tnt));
        assertTrue(m.enroll(tnt, "TNT"));
        assertTrue(m.death(tnt));
        assertEquals("WIN", m.winner());
        m = new FestivalMatch(file);
        m.load();
        assertEquals(FestivalMatch.Phase.FINISHED, m.phase());
        assertTrue(m.eliminated(tnt));
        assertFalse(m.death(tnt));
        assertFalse(m.attack(win, "TNT", 20));
    }

    @Test
    void delayedHitRetainsTheShootersRemainingRecallDelayThroughRestart() throws Exception {
        UUID shooter = UUID.randomUUID();
        Path file = dir.resolve("festival.yml");
        FestivalMatch match = new FestivalMatch(file);
        match.start(100, Map.of(shooter, "WIN"));
        long until = System.currentTimeMillis() + 60_000L;
        match.recordOfflineCombat(shooter, until);
        match.recordOfflineCombat(shooter, until - 5_000L);
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(until, restored.combatUntil(shooter));
    }

    @Test
    void restartUsesOriginalArenaWithoutFreezingQuestOrCombatSettings() throws Exception {
        var planner =
                YamlConfiguration.loadConfiguration(
                        Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile());
        var original = new FestivalSettings(planner);
        UUID id = UUID.randomUUID();
        Path file = dir.resolve("arena.yml");
        FestivalMatch match = new FestivalMatch(file);
        match.start(100, Map.of(id, "WIN"), original.layout);
        assertTrue(match.attack(id, "TNT", 20));
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        planner.set("wild-world", "ishsrpg:next_year");
        planner.set("bases.TNT.home", List.of(600, 5, 125));
        planner.set("special-damage", 27);
        assertThrows(
                IllegalArgumentException.class,
                () -> FestivalSettings.useSavedLayout(planner, restored.layout(), true));
        assertTrue(FestivalSettings.useSavedLayout(planner, restored.layout(), false));
        FestivalSettings active = new FestivalSettings(planner);
        assertEquals(original.layout, active.layout);
        assertEquals(27, active.damage);
        assertEquals(80, restored.hp("TNT"));
        assertFalse(FestivalSettings.useSavedLayout(planner, restored.layout(), false));
    }

    @Test
    void importedRunningRoundRecordsItsExistingArenaOnlyOnce() throws Exception {
        var planner =
                YamlConfiguration.loadConfiguration(
                        Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile());
        var original = new FestivalSettings(planner);
        UUID player = UUID.randomUUID();
        Path file = dir.resolve("older.yml");
        FestivalMatch bundledBeforeLayouts = new FestivalMatch(file);
        bundledBeforeLayouts.start(100, Map.of(player, "WIN"));
        bundledBeforeLayouts.attack(player, "TNT", 20);
        FestivalMatch upgraded = new FestivalMatch(file);
        upgraded.load();
        assertTrue(upgraded.layout().isEmpty());
        upgraded.rememberLayout(original.layout);
        planner.set("bases.TNT.home", List.of(600, 5, 125));
        upgraded.rememberLayout(new FestivalSettings(planner).layout);
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(original.layout, restored.layout());
        assertEquals(80, restored.hp("TNT"));
        assertEquals("WIN", restored.team(player));
    }

    @Test
    void administratorAndLateJoinAndFailedWrite() throws Exception {
        UUID player = UUID.randomUUID();
        FestivalMatch m = new FestivalMatch(dir.resolve("festival.yml"));
        assertTrue(m.start(100, Map.of(player, "RAIBIT")));
        assertNull(m.team(player));
        assertFalse(m.enroll(player, "RAIBIT"));
        assertTrue(m.enroll(player, "LOGIC"));
        assertFalse(m.enroll(player, "WIN"));
        Path invalid = dir.resolve("occupied");
        java.nio.file.Files.writeString(invalid, "occupied");
        FestivalMatch broken = new FestivalMatch(invalid.resolve("match.yml"));
        assertThrows(IllegalStateException.class, () -> broken.start(100, Map.of()));
        assertEquals(FestivalMatch.Phase.WAITING, broken.phase());
    }

    @Test
    void mapSettingsRejectConflictingLandmarksAndTeamsWithoutAttackItems() {
        var path = Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile();
        var config = YamlConfiguration.loadConfiguration(path);
        config.set("library", config.getIntegerList("portal"));
        assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(config));
        var missingWeapons = YamlConfiguration.loadConfiguration(path);
        missingWeapons.set("bases.TNT.weapons", List.of());
        assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(missingWeapons));
    }

    @Test
    void everyTeamHasAnObtainableWeaponAndAllLegendaryIngredientsAreOffered() {
        Path config = Path.of("configs", "ishsMinecraftRpg");
        FestivalSettings set =
                new FestivalSettings(
                        YamlConfiguration.loadConfiguration(
                                config.resolve("festival.yml").toFile()));
        var quests =
                YamlConfiguration.loadConfiguration(config.resolve("festival-quests.yml").toFile())
                        .getConfigurationSection("quests");
        assertEquals(new HashSet<>(FestivalMatch.TEAMS), new HashSet<>(set.weapons.values()));
        set.weapons.forEach(
                (weapon, team) -> assertEquals(team, quests.getString(weapon + ".team")));
        for (String legend : set.legendary) {
            assertEquals("festival_librarian", quests.getString(legend + ".npc"));
            var cost = quests.getConfigurationSection(legend + ".cost");
            assertEquals(2, cost.getKeys(false).size());
            cost.getKeys(false).forEach(id -> assertTrue(quests.isConfigurationSection(id)));
        }
        assertTrue(set.school.contains(305, 156));
        assertFalse(
                set.school.contains(
                        set.bases.get("WIN").core().x(), set.bases.get("WIN").core().z()));
    }
}
