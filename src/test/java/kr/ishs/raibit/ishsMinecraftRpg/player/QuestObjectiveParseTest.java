package kr.ishs.raibit.ishsMinecraftRpg.player;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class QuestObjectiveParseTest {

    @Test
    void parsesValidIntegersIncludingWhitespaceAndSign() {
        assertEquals(0, QuestCommand.parseObjectiveLeft("0"));
        assertEquals(5, QuestCommand.parseObjectiveLeft("5"));
        assertEquals(42, QuestCommand.parseObjectiveLeft(" 42 \t\n"));
        assertEquals(7, QuestCommand.parseObjectiveLeft("+7"));
        assertEquals(-3, QuestCommand.parseObjectiveLeft("-3"));
        assertEquals(Integer.MAX_VALUE, QuestCommand.parseObjectiveLeft(String.valueOf(Integer.MAX_VALUE)));
        assertEquals(Integer.MIN_VALUE, QuestCommand.parseObjectiveLeft(String.valueOf(Integer.MIN_VALUE)));
    }

    @Test
    void rejectsBlankUnresolvedPlaceholderInvalidAndOverflowValues() {
        assertNull(QuestCommand.parseObjectiveLeft(null));
        assertNull(QuestCommand.parseObjectiveLeft(""));
        assertNull(QuestCommand.parseObjectiveLeft("   "));
        assertNull(QuestCommand.parseObjectiveLeft("-"));
        assertNull(QuestCommand.parseObjectiveLeft("+"));
        assertNull(QuestCommand.parseObjectiveLeft("%betonquest_default:objective.ramen_quest.left%"));
        assertNull(QuestCommand.parseObjectiveLeft("abc"));
        assertNull(QuestCommand.parseObjectiveLeft("12x"));
        assertNull(QuestCommand.parseObjectiveLeft("2147483648"));
        assertNull(QuestCommand.parseObjectiveLeft("-2147483649"));
    }
}
