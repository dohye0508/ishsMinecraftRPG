package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;

class BroadcastDirectorTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
    private final List<UUID> live = List.of(a, b, c);
    private final BroadcastDirector director = new BroadcastDirector();

    @Test
    void rotatesInOrderAndResumesAfterAnEmptyField() {
        assertNull(director.choose(List.of(), 0));
        assertEquals(a, director.choose(live, 1_000).player());
        assertEquals(a, director.choose(live, 15_999).player());
        assertEquals(b, director.choose(live, 16_000).player());
        assertEquals(c, director.choose(live, 31_000).player());
        assertEquals(a, director.choose(live, 46_000).player());
        assertNull(director.choose(List.of(), 46_001));
        assertEquals(c, director.choose(List.of(c), 47_000).player());
    }

    @Test
    void aSoloShotMovesToFirstPersonThenStartsAnotherTrackingShot() {
        director.choose(List.of(a), 0);
        assertFalse(director.firstPerson(7_999));
        assertTrue(director.firstPerson(8_000));
        director.choose(List.of(a), 15_000);
        assertFalse(director.firstPerson(15_000));
        director.pin(a);
        assertTrue(director.firstPerson(15_001));
    }

    @Test
    void aCounterattackKeepsBothPlayersOnTheSameSidesUntilOneLeaves() {
        director.fight(a, b, 0);
        var duel = director.choose(live, 0);
        assertEquals(a, duel.player());
        assertEquals(b, duel.opponent());
        director.fight(b, a, 4_900);
        assertEquals(duel, director.choose(live, 5_000));
        assertEquals(BroadcastDirector.Shot.solo(a), director.choose(List.of(a, c), 5_001));
    }

    @Test
    void staysOnTheBeaconBetweenHitsWithoutDelayingTheRotation() {
        director.strike(a, "WIN", false, 0);
        var attack = director.choose(live, 0);
        for (int t = 1; t < 15; t++) {
            if (t % 4 == 0) director.strike(a, "WIN", false, t * 1000L);
            assertEquals(attack, director.choose(live, t * 1000L));
        }
        assertEquals(BroadcastDirector.Shot.solo(b), director.choose(live, 15_000));
    }

    @Test
    void chaseTurnsAcrossNorthWithoutTakingTheLongWayAround() {
        double next = BroadcastCamera.turn(Math.toRadians(179), Math.toRadians(-179));
        assertTrue(next > Math.toRadians(179) && next < Math.toRadians(181));
        assertTrue(Math.abs(BroadcastCamera.turn(0, Math.PI)) <= Math.toRadians(3));
    }

    @Test
    void holdsEachShotAndPrefersCapturesThenSiegeThenLiveFights() {
        director.choose(live, 0);
        director.fight(b, c, 1_000);
        assertEquals(a, director.choose(live, 4_999).player());
        assertEquals(b, director.choose(live, 5_000).player());
        director.strike(c, "WIN", false, 6_000);
        director.fight(a, b, 7_000);
        assertEquals(new BroadcastDirector.Shot(c, null, "WIN"), director.choose(live, 10_000));
        director.strike(c, "WIN", true, 11_000);
        director.strike(a, "TNT", false, 12_000);
        assertEquals(c, director.choose(live, 14_999).player());
        assertEquals("WIN", director.choose(live, 15_000).base());
        assertEquals(a, director.choose(live, 20_000).player());
    }

    @Test
    void dropsStaleEventsAndUsesTheOtherSideOfAnOfflineAttack() {
        director.choose(live, 0);
        director.fight(b, c, 1_000);
        assertEquals(a, director.choose(live, 10_000).player());
        director.fight(b, c, 11_000);
        assertEquals(c, director.choose(List.of(a, c), 11_000).player());
        director.strike(b, "TNT", false, 15_000);
        assertEquals("TNT", director.choose(List.of(a, c), 16_000).base());
    }

    @Test
    void aPinIgnoresHighlightsButEndsImmediatelyOnDeathOrDisconnect() {
        director.pin(b);
        director.strike(c, "WIN", true, 1_000);
        assertEquals(b, director.choose(live, 2_000).player());
        assertEquals(b, director.choose(live, 20_000).player());
        director.unavailable(b, 20_001);
        assertFalse(director.fixed());
        assertNull(director.choose(List.of(b), 20_002));
        assertEquals(a, director.choose(live, 20_003).player());
        director.pin(c);
        assertEquals(c, director.choose(live, 20_004).player());
        assertEquals(a, director.choose(List.of(a), 20_005).player());
        assertFalse(director.fixed());
    }

    @Test
    void onlyAClublessNonMemberMayBroadcastEvenAfterElimination(@TempDir Path dir) {
        FestivalMatch match = new FestivalMatch(dir.resolve("festival.yml"));
        assertFalse(FestivalBroadcast.eligible(match, a, "WIN"));
        match.start(10, Map.of(a, "WIN", b, "TNT"));
        assertTrue(FestivalBroadcast.eligible(match, c, null));
        assertFalse(FestivalBroadcast.eligible(match, a, null));
        assertTrue(match.attack(b, "WIN", 10));
        assertTrue(match.death(a));
        assertFalse(FestivalBroadcast.eligible(match, a, null));
    }
}
