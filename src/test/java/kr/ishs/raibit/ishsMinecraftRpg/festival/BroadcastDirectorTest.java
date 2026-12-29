package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;

class BroadcastDirectorTest {
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
    private final List<UUID> live = List.of(a, b, c);
    private static final BiPredicate<BroadcastDirector.Shot, BroadcastDirector.Shot> BOTH = (first, other) -> true;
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
    void damageInterruptsTrackingAndContinuedHitsOutlastTheOrdinaryRotation() {
        director.choose(live, 0);
        director.strike(b, "WIN", false, 100);
        var attack = new BroadcastDirector.Shot(b, null, "WIN");
        for (int t = 0; t < 18; t++) {
            if (t % 4 == 0) director.strike(b, "WIN", false, 100 + t * 1000L);
            assertEquals(attack, director.choose(live, 100 + t * 1000L));
        }
        assertEquals(BroadcastDirector.Shot.solo(c), director.choose(live, 21_100));
    }

    @Test
    void chaseTurnsAcrossNorthWithoutTakingTheLongWayAround() {
        double next = BroadcastCamera.turn(Math.toRadians(179), Math.toRadians(-179));
        assertTrue(next > Math.toRadians(179) && next < Math.toRadians(181));
        assertTrue(Math.abs(BroadcastCamera.turn(0, Math.PI)) <= Math.toRadians(3));
    }

    @Test
    void singleCameraImmediatelyPrefersCaptureThenSiegeThenFights() {
        director.choose(live, 0);
        director.fight(b, c, 100);
        assertEquals(new BroadcastDirector.Shot(b, c, null), director.choose(live, 101));
        director.strike(a, "WIN", false, 200);
        assertEquals(new BroadcastDirector.Shot(a, null, "WIN"), director.choose(live, 201));
        director.strike(c, "TNT", true, 300);
        assertEquals(new BroadcastDirector.Shot(null, null, "TNT"), director.choose(live, 301));
        assertNull(director.second());
    }

    @Test
    void independentFightsStayOnTheirOwnSidesAndReturnToOneCamera() {
        UUID d = UUID.randomUUID();
        var four = List.of(a, b, c, d);
        director.fight(a, b, 100);
        var first = director.choose(four, 100, BOTH);
        director.fight(b, a, 200);
        director.fight(a, c, 210);
        assertEquals(first, director.choose(four, 220, BOTH));
        assertNull(director.second());
        director.fight(c, d, 250);
        assertEquals(first, director.choose(four, 300, BOTH));
        assertEquals(new BroadcastDirector.Shot(c, d, null), director.second());
        director.fight(d, c, 5_000);
        assertEquals(new BroadcastDirector.Shot(c, d, null), director.choose(four, 5_300, BOTH));
        assertNull(director.second());
    }

    @Test
    void twoBasesCanSplitButRepeatedAttacksOnOneBaseCannot() {
        director.strike(a, "WIN", false, 0);
        director.strike(b, "WIN", false, 20);
        director.choose(live, 20, BOTH);
        assertNull(director.second());
        director.strike(c, "LOGIC", false, 30);
        assertEquals("WIN", director.choose(live, 30, BOTH).base());
        assertEquals("LOGIC", director.second().base());
        director.strike(c, "LOGIC", true, 40);
        assertEquals("LOGIC", director.choose(live, 40).base());
        assertNull(director.second());
    }

    @Test
    void siegeAndFightSplitUntilPinOrDisconnect() {
        director.fight(a, b, 0);
        var duel = director.choose(live, 0, BOTH);
        director.strike(c, "WIN", false, 300);
        assertEquals(duel, director.choose(live, 300, BOTH));
        assertEquals("WIN", director.second().base());
        assertEquals("WIN", director.choose(List.of(a, c), 400, BOTH).base());
        assertNull(director.second());
        director.pin(a);
        director.fight(a, b, 500);
        assertEquals(BroadcastDirector.Shot.solo(a), director.choose(live, 600, BOTH));
        assertNull(director.second());
    }

    @Test
    void staleEventsDropAndOfflineChargesStillShowTheBase() {
        director.choose(live, 0);
        director.fight(b, c, 1_000);
        assertEquals(a, director.choose(live, 10_000).player());
        director.strike(b, "TNT", false, 15_000);
        assertEquals(new BroadcastDirector.Shot(null, null, "TNT"), director.choose(List.of(a, c), 16_000));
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
