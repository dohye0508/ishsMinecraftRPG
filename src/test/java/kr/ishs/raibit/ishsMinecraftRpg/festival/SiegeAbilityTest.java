package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

class SiegeAbilityTest {
    @Test
    void percentRollsRoundedDamageWithAMinimumForStandingCores() {
        SiegeAbility percent = ability("type", "PERCENT", "percent", 31.4);
        Random random = new Random(1L);
        assertEquals(31, percent.roll(100, 0, random));
        assertEquals(16, percent.roll(50, 0, random));
        assertEquals(1, percent.roll(1, 0, random));
        assertEquals(0, percent.roll(0, 0, random));
    }

    @Test
    void swarmAddsAlliesAndHonoursTheCap() {
        SiegeAbility swarm =
                ability(
                        "type", "SWARM",
                        "damage", 8,
                        "per-member", 6,
                        "max", 40,
                        "radius", 10);
        Random random = new Random(1L);
        assertEquals(14, swarm.roll(100, 1, random));
        assertEquals(26, swarm.roll(100, 3, random));
        assertEquals(40, swarm.roll(100, 6, random));
        assertEquals(8, swarm.roll(100, -2, random));
    }

    @Test
    void gambleFollowsTheConfiguredWeights() {
        SiegeAbility gamble =
                ability(
                        "type", "GAMBLE",
                        "damage", 0,
                        "outcomes.0", 40,
                        "outcomes.10", 30,
                        "outcomes.25", 20,
                        "outcomes.50", 10);
        Random random = new Random(20251130L);
        int rolls = 100_000;
        Map<Integer, Integer> counts = new HashMap<>();
        for (int i = 0; i < rolls; i++)
            counts.merge(gamble.roll(100, 0, random), 1, Integer::sum);
        assertEquals(Set.of(0, 10, 25, 50), counts.keySet());
        assertFrequency(counts, 0, .40, rolls);
        assertFrequency(counts, 10, .30, rolls);
        assertFrequency(counts, 25, .20, rolls);
        assertFrequency(counts, 50, .10, rolls);
    }

    @Test
    void gambleWithOneOutcomeAlwaysReturnsThatOutcome() {
        SiegeAbility gamble = ability("type", "GAMBLE", "outcomes.17", 1);
        Random random = new Random(2L);
        for (int i = 0; i < 100; i++) assertEquals(17, gamble.roll(100, 0, random));
    }

    @Test
    void nonScalingTypesRollTheirConfiguredDamage() {
        Random random = new Random(1L);
        for (String type :
                List.of(
                        "DAMAGE", "THROW", "PULL", "LOCK", "REVEAL",
                        "CHARGE", "CORRODE", "CART", "RALLY", "DRAIN"))
            assertEquals(7, flat(type).roll(100, 0, random), type);
    }

    @Test
    void rangeAndRadiusAreAliases() {
        assertEquals(20, ability("type", "THROW", "damage", 5, "range", 20).radius());
        assertEquals(12, ability("type", "THROW", "damage", 5, "radius", 12).radius());
    }

    @Test
    void invalidAbilitiesAreRejected() {
        assertInvalid("type", "UNKNOWN", "damage", 1);
        assertInvalid("type", "THROW", "damage", 1);
        assertInvalid("type", "CHARGE", "damage", 1);
        assertInvalid("type", "PERCENT", "percent", 0);
        assertInvalid("type", "PERCENT", "percent", 150);
        assertInvalid("type", "GAMBLE");
        assertInvalid("type", "GAMBLE", "outcomes.foo", 1);
        assertInvalid("type", "GAMBLE", "outcomes.10", 0);
        assertInvalid(
                "type", "SWARM",
                "damage", 10,
                "per-member", 1,
                "max", 5,
                "radius", 10);
        assertInvalid("type", "DAMAGE", "damage", 0);
    }

    @Test
    void lockAndRallyMayHaveZeroDamage() {
        assertDoesNotThrow(() -> ability("type", "LOCK", "damage", 0, "seconds", 15));
        assertDoesNotThrow(
                () -> ability("type", "RALLY", "damage", 0, "radius", 10, "seconds", 8));
    }

    private static void assertFrequency(
            Map<Integer, Integer> counts, int damage, double expected, int rolls) {
        double actual = counts.getOrDefault(damage, 0) / (double) rolls;
        assertTrue(
                Math.abs(actual - expected) <= .015,
                () -> damage + " expected " + expected + " but was " + actual);
    }

    private static SiegeAbility flat(String type) {
        return ability(
                "type", type,
                "damage", 7,
                "range", 5,
                "radius", 5,
                "seconds", 5);
    }

    private static void assertInvalid(Object... values) {
        assertThrows(IllegalArgumentException.class, () -> ability(values));
    }

    private static SiegeAbility ability(Object... values) {
        YamlConfiguration config = new YamlConfiguration();
        for (int i = 0; i < values.length; i += 2) config.set((String) values[i], values[i + 1]);
        return SiegeAbility.read("test_item", config);
    }
}
