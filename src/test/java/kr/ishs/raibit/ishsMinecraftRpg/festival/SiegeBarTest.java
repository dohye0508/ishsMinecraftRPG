package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class SiegeBarTest {
    private static String plain(int hp, int max, int dealt) {
        return PlainTextComponentSerializer.plainText()
                .serialize(SiegeBar.text("WIN", NamedTextColor.RED, hp, max, dealt));
    }

    @Test
    void segmentsFollowHealth() {
        assertEquals(20, SiegeBar.filled(1000, 1000));
        assertEquals(10, SiegeBar.filled(500, 1000));
        assertEquals(0, SiegeBar.filled(0, 1000));
    }

    @Test
    void anyDamageShowsAndAStandingBaseIsNeverEmpty() {
        assertEquals(19, SiegeBar.filled(999, 1000));
        assertEquals(1, SiegeBar.filled(1, 1000));
    }

    @Test
    void healthOutsideTheRangeStaysOnTheBar() {
        assertEquals(20, SiegeBar.filled(1500, 1000));
        assertEquals(0, SiegeBar.filled(-5, 1000));
        assertEquals(0, SiegeBar.filled(0, 0));
    }

    @Test
    void textNamesTheBaseWithItsHealthAndTheLastHit() {
        assertEquals("WIN 거점\n" + "▌".repeat(20) + "\n910 / 1000  -90", plain(910, 1000, 90));
        assertEquals("WIN 거점\n" + "▌".repeat(20) + "\n910 / 1000", plain(910, 1000, 0));
    }

    @Test
    void aFallenBaseSaysSo() {
        assertTrue(plain(0, 1000, 600).startsWith("WIN 거점 함락\n"));
    }
}
