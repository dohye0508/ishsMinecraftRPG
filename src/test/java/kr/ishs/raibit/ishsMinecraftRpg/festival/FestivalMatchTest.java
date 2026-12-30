package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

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
    void contributionsCountOnlyEffectiveDamageAndRestorationAcrossRestarts() throws Exception {
        Path file = dir.resolve("contributions.yml");
        UUID striker = UUID.randomUUID(), defender = UUID.randomUUID(), ally = UUID.randomUUID();
        FestivalMatch match = new FestivalMatch(file);
        match.start(100, Map.of(striker, "WIN", defender, "TNT", ally, "WIN"));
        assertTrue(match.attack(striker, "TNT", 30));
        assertTrue(match.repair(defender, 50, 100));
        assertFalse(match.repair(defender, 50, 100));
        assertEquals(1, match.contributionRank(striker));
        assertEquals(1, match.contributionRank(defender));
        assertEquals(0, match.contributionRank(ally));

        FestivalMatch resumed = new FestivalMatch(file);
        resumed.load();
        assertTrue(resumed.attack(defender, "WIN", 8));
        assertTrue(resumed.attack(ally, "TNT", 10, 20, 100));
        assertTrue(resumed.attack(striker, "TNT", Integer.MAX_VALUE));
        assertFalse(resumed.attack(ally, "TNT", 5, 20, 100));
        assertTrue(resumed.death(defender));
        assertTrue(resumed.finish());

        FestivalMatch finished = new FestivalMatch(file);
        finished.load();
        assertEquals(new FestivalMatch.Contribution(120, 0, 1), finished.contribution(striker));
        assertEquals(new FestivalMatch.Contribution(8, 30, 0), finished.contribution(defender));
        assertEquals(new FestivalMatch.Contribution(10, 8, 0), finished.contribution(ally));
        assertEquals(2, finished.contributionRank(defender));
        assertEquals(3, finished.contributionRank(ally));
        finished.reset();
        assertEquals(0, finished.contribution(striker).total());
        assertTrue(finished.start(100, Map.of(striker, "WIN")));
        FestivalMatch nextRound = new FestivalMatch(file);
        nextRound.load();
        assertEquals(FestivalMatch.Contribution.NONE, nextRound.contribution(striker));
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
    void aRoundSavedWithTheOldSingleLecternKeepsRunning() {
        var config = YamlConfiguration.loadConfiguration(Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile());
        Map<String, Object> saved = new HashMap<>(FestivalSettings.readLayout(config));
        saved.put("library", List.of(257, -34, 135));
        assertFalse(FestivalSettings.useSavedLayout(config, saved, false));
        assertFalse(FestivalSettings.useSavedLayout(config, saved, true));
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
        config.set("portal", new FestivalSettings(config).library.getFirst().at().list());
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

    @Test
    void roundKeepsItsStartingMaxHealthAndHealsNeverOverflow() throws Exception {
        Path file = dir.resolve("max.yml");
        UUID win = UUID.randomUUID(), tnt = UUID.randomUUID();
        FestivalMatch m = new FestivalMatch(file);
        assertTrue(m.start(100, Map.of(win, "WIN", tnt, "TNT")));
        assertEquals(100, m.maxHealth(150));
        assertTrue(m.attack(tnt, "WIN", 20));
        assertTrue(m.repair(win, Integer.MAX_VALUE, m.maxHealth(150)));
        assertEquals(100, m.hp("WIN"));
        assertTrue(m.attack(tnt, "WIN", 30));
        assertTrue(m.attack(win, "TNT", 1, Integer.MAX_VALUE, m.maxHealth(150)));
        assertEquals(100, m.hp("WIN"));
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(100, restored.maxHealth(150));

        Path legacy = dir.resolve("legacy.yml");
        java.nio.file.Files.writeString(legacy, java.nio.file.Files.readString(file).replaceAll("(?m)^max-health:.*\\R", ""));
        FestivalMatch old = new FestivalMatch(legacy);
        old.load();
        assertEquals(150, old.maxHealth(150));
    }

    @Test
    void malformedSiegeAndRepairSectionsAreRejectedForTheRightReason() {
        var path = Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile();
        Map<String, java.util.function.Consumer<YamlConfiguration>> cases = new LinkedHashMap<>();
        cases.put("siege 는", c -> c.set("siege", List.of()));
        cases.put("repair.cost 는", c -> c.set("repair.cost", List.of("IRON_INGOT")));
        cases.put("repair.cost 재료", c -> c.createSection("repair.cost", Map.of("AIR", 4)));
        cases.put("speed, percent", c -> c.set("siege.win_can.speed", Double.NaN));
        cases.put("outcomes 는", c -> c.set("siege.logic_chip.outcomes", List.of(0, 10)));
        cases.put("seconds 는", c -> c.set("siege.tnt_rust.seconds", Double.POSITIVE_INFINITY));
        cases.put("damage 는", c -> c.set("siege.quasar_bucket.damage", Double.NaN));
        cases.put("damage 는 0 이상", c -> c.set("siege.win_can.damage", 2.5));
        cases.put("outcomes.10", c -> c.createSection("siege.logic_chip.outcomes", Map.of("0", 40, "10", 4294967297L)));
        cases.put("repair.amount", c -> c.set("repair.amount", -1));
        cases.forEach(
                (message, change) -> {
                    var config = YamlConfiguration.loadConfiguration(path);
                    change.accept(config);
                    var error = assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(config), message);
                    assertTrue(error.getMessage().contains(message), message + " / " + error.getMessage());
                });
        var heavy = YamlConfiguration.loadConfiguration(path);
        heavy.createSection("siege.logic_chip.outcomes", Map.of("0", 1_000_000, "10", 1_000_000));
        assertDoesNotThrow(() -> new FestivalSettings(heavy));
    }

    @Test
    void roundSavedBeforeTheCapWasRecordedAdoptsTheConfiguredHealthOnce() throws Exception {
        Path file = dir.resolve("legacy-round.yml");
        UUID win = UUID.randomUUID();
        FestivalMatch m = new FestivalMatch(file);
        m.start(100, Map.of(win, "WIN"));
        java.nio.file.Files.writeString(file, java.nio.file.Files.readString(file).replaceAll("(?m)^max-health:.*\\R", ""));
        FestivalMatch legacy = new FestivalMatch(file);
        legacy.load();
        assertEquals(120, legacy.maxHealth(120));
        legacy.rememberMaxHealth(120);
        legacy.rememberMaxHealth(80);
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(120, restored.maxHealth(80));
    }

    @Test
    void drainHealsOwnBaseAndSurvivesRestart() throws Exception {
        Path file = dir.resolve("drain.yml");
        UUID win = UUID.randomUUID(), tnt = UUID.randomUUID();
        FestivalMatch match = new FestivalMatch(file);
        assertTrue(match.start(100, Map.of(win, "WIN", tnt, "TNT")));
        assertTrue(match.attack(tnt, "WIN", 20));
        assertTrue(match.attack(win, "TNT", 15, 15, 100));
        assertEquals(85, match.hp("TNT"));
        assertEquals(95, match.hp("WIN"));

        match = new FestivalMatch(file);
        match.load();
        assertEquals(85, match.hp("TNT"));
        assertEquals(95, match.hp("WIN"));
        assertTrue(match.attack(win, "TNT", 15, 15, 100));
        assertEquals(70, match.hp("TNT"));
        assertEquals(100, match.hp("WIN"));

        assertTrue(match.attack(tnt, "WIN", 100));
        assertEquals(0, match.hp("WIN"));
        assertTrue(match.attack(win, "TNT", 15, 15, 100));
        assertEquals(55, match.hp("TNT"));
        assertEquals(0, match.hp("WIN"));
    }

    @Test
    void repairRequiresAPlayingMemberAndSurvivesRestart() throws Exception {
        Path file = dir.resolve("repair.yml");
        UUID win = UUID.randomUUID(), tnt = UUID.randomUUID();
        FestivalMatch match = new FestivalMatch(file);
        assertTrue(match.start(100, Map.of(win, "WIN", tnt, "TNT")));
        assertTrue(match.attack(tnt, "WIN", 10));
        assertFalse(match.repair(UUID.randomUUID(), 5, 100));
        assertFalse(match.repair(win, 0, 100));
        assertTrue(match.repair(win, 5, 100));
        assertEquals(95, match.hp("WIN"));

        match = new FestivalMatch(file);
        match.load();
        assertEquals(95, match.hp("WIN"));
        assertTrue(match.repair(win, 20, 100));
        assertEquals(100, match.hp("WIN"));
        assertFalse(match.repair(win, 1, 100));
        assertTrue(match.attack(tnt, "WIN", 100));
        assertEquals(0, match.hp("WIN"));
        assertFalse(match.repair(win, 5, 100));
    }

    @Test
    void repairRefusesAfterTheMatchHasFinished() {
        UUID win = UUID.randomUUID(), tnt = UUID.randomUUID();
        FestivalMatch match = new FestivalMatch(dir.resolve("finished-repair.yml"));
        assertTrue(match.start(100, Map.of(win, "WIN", tnt, "TNT")));
        assertTrue(match.attack(tnt, "WIN", 10));
        for (String empty : List.of("QUASAR", "PLUTONIUM", "LOGIC", "LOTTOL"))
            assertTrue(match.attack(win, empty, 100));
        assertTrue(match.attack(win, "TNT", 100));
        assertTrue(match.death(tnt));
        assertEquals(FestivalMatch.Phase.FINISHED, match.phase());
        assertEquals(90, match.hp("WIN"));
        assertFalse(match.repair(win, 5, 100));
    }

    @Test
    void aliveDependsOnStandingBaseThenRemainingLives() {
        UUID win = UUID.randomUUID(), tnt = UUID.randomUUID();
        FestivalMatch match = new FestivalMatch(dir.resolve("alive.yml"));
        assertTrue(match.start(100, Map.of(win, "WIN", tnt, "TNT")));
        assertTrue(match.alive("WIN"));
        assertTrue(match.alive("QUASAR"));
        assertTrue(match.attack(tnt, "WIN", 100));
        assertEquals(0, match.hp("WIN"));
        assertTrue(match.alive("WIN"));
        assertTrue(match.death(win));
        assertFalse(match.alive("WIN"));
        assertTrue(match.attack(tnt, "QUASAR", 100));
        assertEquals(0, match.hp("QUASAR"));
        assertFalse(match.alive("QUASAR"));
    }

    @Test
    void realFestivalConfigSpecialisesEveryWeapon() {
        FestivalSettings settings =
                new FestivalSettings(
                        YamlConfiguration.loadConfiguration(
                                Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile()));
        for (String weapon : settings.weapons.keySet())
            assertTrue(settings.siege.containsKey(weapon), weapon);
        assertEquals(
                2,
                settings.weapons.values().stream().filter("PLUTONIUM"::equals).count());
        assertEquals(15, settings.siege.size(), "특수 아이템 12개와 전설 아이템 3개");
        assertEquals(new SiegeAbility(SiegeAbility.Type.REVEAL, 600, 10000, 180, 8, 0, 0, 0, 0, List.of()),
                settings.siege.get("legend_changbong"));
        assertEquals(new SiegeAbility(SiegeAbility.Type.RALLY, 600, 10, 300, 8, 0, 0, 0, 0, List.of()),
                settings.siege.get("legend_park"));
        assertEquals(new SiegeAbility(SiegeAbility.Type.PULL, 600, 10, 0, 8, 0, 0, 0, 0, List.of()),
                settings.siege.get("legend_wisdom"));
        for (String legend : settings.legendary)
            assertTrue(TestSupport.plugin("items.yml").getStringList("items." + legend + ".lore").toString().contains("거점 피해 " + settings.siege.get(legend).damage()), legend + " 설명의 숫자가 실제 피해와 같다");
        assertEquals(SiegeAbility.Type.CORRODE, settings.siege.get("tnt_rust").type());
        assertTrue(settings.repairAmount > 0);
        assertFalse(settings.repairCost.isEmpty());
        assertTrue(settings.hitCooldownSeconds > 0);
    }

    @Test
    void legendaryItemsWithoutASiegeEntryStillDestroyTheBase() {
        var config = YamlConfiguration.loadConfiguration(Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile());
        config.set("siege.legend_park", null);
        var settings = new FestivalSettings(config);
        assertEquals(SiegeAbility.Type.DAMAGE, settings.siege.get("legend_park").type());
        assertTrue(settings.siege.get("legend_park").damage() >= settings.health);
    }

    @Test
    void settingsRejectUnknownSiegeWeaponsAndRepairWithoutCost() {
        var path = Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile();
        var unknownWeapon = YamlConfiguration.loadConfiguration(path);
        unknownWeapon.set("siege.not_a_weapon.type", "DAMAGE");
        unknownWeapon.set("siege.not_a_weapon.damage", 1);
        assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(unknownWeapon));

        var emptyCost = YamlConfiguration.loadConfiguration(path);
        emptyCost.set("repair.amount", 5);
        emptyCost.set("repair.cost", null);
        emptyCost.createSection("repair.cost");
        assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(emptyCost));
    }

    @Test
    void aMemberMayMoveToAnotherStandingClubDuringTheRound(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("festival.yml");
        FestivalMatch match = new FestivalMatch(file);
        UUID p = UUID.randomUUID(), q = UUID.randomUUID(), r = UUID.randomUUID();
        assertFalse(match.move(p, "TNT"), "경기 전에는 옮길 팀이 없다");
        match.start(10, Map.of(p, "WIN", q, "TNT", r, "LOGIC"));
        assertTrue(match.attack(p, "TNT", 4));
        assertTrue(match.move(p, "LOGIC"));
        assertEquals("LOGIC", match.team(p));
        assertEquals(4, match.contribution(p).damage(), "지금까지의 기여는 그대로");
        assertTrue(match.move(p, "WIN"), "몇 번이든 옮길 수 있다");
        assertFalse(match.move(p, "RAIBIT"), "경기에 없는 동아리");
        assertTrue(match.attack(p, "TNT", 6));
        assertFalse(match.move(p, "TNT"), "함락된 동아리");
        assertTrue(match.death(q));
        assertFalse(match.move(q, "WIN"), "탈락한 사람");

        FestivalMatch loaded = new FestivalMatch(file);
        loaded.load();
        assertEquals("WIN", loaded.team(p));

        assertTrue(match.leave(p));
        assertNull(match.team(p));
        assertFalse(match.playing(p));
        assertFalse(match.leave(p));
        assertTrue(match.running());
        assertTrue(match.enroll(p, "LOGIC"), "나갔던 사람도 다시 들어온다");
    }
}
