package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class SiegeGuardTest {
    @Test
    void hitCooldownBlocksUntilItExpires() {
        SiegeGuard guard = new SiegeGuard();
        assertEquals(0, guard.hitWait("WIN", 1_000L));
        guard.hit("WIN", 1_000L, 3_000L);
        assertEquals(3_000L, guard.hitWait("WIN", 1_000L));
        assertEquals(1L, guard.hitWait("WIN", 3_999L));
        assertEquals(0L, guard.hitWait("WIN", 4_000L));
        assertEquals(0L, guard.hitWait("WIN", 5_000L));
    }

    @Test
    void lockZeroesHitWaitOnlyWhileActive() {
        SiegeGuard guard = new SiegeGuard();
        guard.hit("WIN", 1_000L, 10_000L);
        assertTrue(guard.hitWait("WIN", 2_000L) > 0);
        guard.lock("WIN", 2_000L, 3_000L);
        assertTrue(guard.locked("WIN", 4_999L));
        assertEquals(1L, guard.lockLeft("WIN", 4_999L));
        assertEquals(0L, guard.hitWait("WIN", 4_999L));
        assertFalse(guard.locked("WIN", 5_000L));
        assertEquals(0L, guard.lockLeft("WIN", 5_000L));
        assertEquals(6_000L, guard.hitWait("WIN", 5_000L));
    }

    @Test
    void lockExtensionKeepsTheLaterEnd() {
        SiegeGuard guard = new SiegeGuard();
        guard.lock("WIN", 1_000L, 2_000L);
        guard.lock("WIN", 2_000L, 500L);
        assertTrue(guard.locked("WIN", 2_999L));
        assertFalse(guard.locked("WIN", 3_000L));
        guard.lock("WIN", 2_500L, 2_000L);
        assertTrue(guard.locked("WIN", 4_499L));
        assertFalse(guard.locked("WIN", 4_500L));
    }

    @Test
    void repairCooldownsAreIndependentPerTeam() {
        SiegeGuard guard = new SiegeGuard();
        guard.repaired("WIN", 1_000L, 3_000L);
        assertEquals(2_500L, guard.repairWait("WIN", 1_500L));
        assertEquals(0L, guard.repairWait("TNT", 1_500L));
        guard.repaired("TNT", 2_000L, 1_000L);
        assertEquals(1_500L, guard.repairWait("WIN", 2_500L));
        assertEquals(500L, guard.repairWait("TNT", 2_500L));
        assertEquals(0L, guard.repairWait("TNT", 3_000L));
        assertEquals(1_000L, guard.repairWait("WIN", 3_000L));
        assertEquals(0L, guard.repairWait("WIN", 4_000L));
    }

    @Test
    void attackIsRememberedForTheAskedTimePerTeam() {
        SiegeGuard guard = new SiegeGuard();
        assertFalse(guard.attackedWithin("WIN", 1_000L, 5_000L));
        guard.attacked("WIN", 1_000L, 0);
        assertTrue(guard.attackedWithin("WIN", 5_999L, 5_000L));
        assertFalse(guard.attackedWithin("WIN", 6_000L, 5_000L));
        assertTrue(guard.attackedWithin("WIN", 6_000L, 10_000L));
        assertFalse(guard.attackedWithin("TNT", 1_000L, 5_000L));
        guard.clear();
        assertFalse(guard.attackedWithin("WIN", 1_000L, 5_000L));
    }

    @Test
    void recentDamageSurvivesAnAttackWithoutDamage() {
        SiegeGuard guard = new SiegeGuard();
        assertEquals(0, guard.recentDamage("WIN", 1_000L, 2_000L));
        guard.attacked("WIN", 1_000L, 90);
        guard.attacked("WIN", 2_000L, 0);
        assertEquals(90, guard.recentDamage("WIN", 2_999L, 2_000L));
        assertEquals(0, guard.recentDamage("WIN", 3_000L, 2_000L));
        guard.attacked("WIN", 4_000L, 13);
        assertEquals(13, guard.recentDamage("WIN", 4_000L, 2_000L));
        guard.clear();
        assertEquals(0, guard.recentDamage("WIN", 4_000L, 2_000L));
    }
}
