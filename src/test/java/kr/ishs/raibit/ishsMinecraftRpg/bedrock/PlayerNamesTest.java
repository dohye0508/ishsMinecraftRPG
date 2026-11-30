package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PlayerNamesTest {

    private static final List<String> PREFIXES = List.of(".", "+");

    @Test
    void exactNameWinsIgnoringCase() {
        assertEquals("Steve", PlayerNames.resolve("steve", List.of("Steve", ".Steve"), PREFIXES));
        assertEquals(".Steve", PlayerNames.resolve(".steve", List.of("Steve", ".Steve"), PREFIXES));
    }

    @Test
    void bedrockAndEducationPlayersFoundWithoutPrefix() {
        assertEquals(".Alex", PlayerNames.resolve("Alex", List.of(".Alex", "Notch"), PREFIXES));
        assertEquals("+Mark", PlayerNames.resolve("mark", List.of("+Mark", "Notch"), PREFIXES));
        assertEquals("+Mark_2", PlayerNames.resolve("Mark_2", List.of("+Mark", "+Mark_2"), PREFIXES));
    }

    @Test
    void ambiguousOrMissingReturnsNull() {
        assertNull(PlayerNames.resolve("Mark", List.of(".Mark", "+Mark"), PREFIXES));
        assertNull(PlayerNames.resolve("Nobody", List.of(".Mark", "Steve"), PREFIXES));
        assertNull(PlayerNames.resolve("  ", List.of("Steve"), PREFIXES));
        assertNull(PlayerNames.resolve(null, List.of("Steve"), PREFIXES));
    }

    @Test
    void stripRemovesOnlyOneLeadingPrefix() {
        assertEquals("Steve", PlayerNames.strip(".Steve", PREFIXES));
        assertEquals("Mark", PlayerNames.strip("+Mark", PREFIXES));
        assertEquals("Steve", PlayerNames.strip("Steve", PREFIXES));
        assertEquals(".", PlayerNames.strip(".", PREFIXES), "접두사만 있는 이름은 그대로 둔다");
    }

    @Test
    void completionMatchesWithOrWithoutPrefix() {
        List<String> online = List.of("Steve", ".Stella", "+Mark", "Notch");
        assertEquals(List.of("Steve", ".Stella"), PlayerNames.complete("ste", online, PREFIXES));
        assertEquals(List.of(".Stella"), PlayerNames.complete(".st", online, PREFIXES));
        assertEquals(List.of("+Mark"), PlayerNames.complete("ma", online, PREFIXES));
        assertEquals(online, PlayerNames.complete("", online, PREFIXES));
    }
}
