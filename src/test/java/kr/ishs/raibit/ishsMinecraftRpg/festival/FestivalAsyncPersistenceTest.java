package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FestivalAsyncPersistenceTest {

    @TempDir
    Path tempDir;

    @Test
    void festivalMatchCoalescesAsyncUpdatesAndPreservesFinalStateAndSyncReset() throws Exception {
        Path file = tempDir.resolve("match.yml");
        Logger log = Logger.getLogger("festival-async-test");
        FestivalMatch match = new FestivalMatch(file);
        match.enableAsyncSaves(log);

        UUID attacker = UUID.randomUUID();
        UUID defender = UUID.randomUUID();
        assertTrue(match.start(1000, Map.of(attacker, "WIN", defender, "TNT")));

        for (int i = 0; i < 200; i++) {
            assertTrue(match.attack(attacker, "TNT", 2));
        }
        assertEquals(600, match.hp("TNT"));

        match.flushAndClose();

        FestivalMatch reloaded = new FestivalMatch(file);
        reloaded.load();
        assertEquals(FestivalMatch.Phase.RUNNING, reloaded.phase());
        assertEquals(600, reloaded.hp("TNT"));
        assertEquals(1000, reloaded.hp("WIN"));
        assertEquals("WIN", reloaded.team(attacker));
        assertEquals("TNT", reloaded.team(defender));

        // Reset after enabling async saves again must write synchronously and never be overwritten.
        match.enableAsyncSaves(log);
        assertTrue(match.attack(attacker, "TNT", 10));
        match.reset();
        match.flushAndClose();

        FestivalMatch afterReset = new FestivalMatch(file);
        afterReset.load();
        assertEquals(FestivalMatch.Phase.WAITING, afterReset.phase());
        assertEquals(2, afterReset.round());
        assertFalse(afterReset.running());
    }

    @Test
    void schoolSupplyCoalescesAsyncRecordsAndSyncResetClearsDiskState() throws Exception {
        Path file = tempDir.resolve("supply.yml");
        Logger log = Logger.getLogger("supply-async-test");
        SchoolSupply supply = new SchoolSupply(file);
        supply.enableAsyncSaves(log);

        long start = 1_700_000_000_000L;
        supply.begin(1, start);
        UUID player = UUID.randomUUID();
        for (int i = 0; i < 200; i++) {
            supply.record("fish", "WIN", player, start + i * 10L);
        }
        assertEquals(200, supply.teamUsed("WIN", "fish"));
        assertEquals(200, supply.playerUsed(player, "fish"));

        supply.flushAndClose();

        SchoolSupply reloaded = new SchoolSupply(file);
        reloaded.load();
        assertEquals(1, reloaded.round());
        assertEquals(start, reloaded.startedAt());
        assertEquals(200, reloaded.teamUsed("WIN", "fish"));
        assertEquals(200, reloaded.playerUsed(player, "fish"));

        supply.enableAsyncSaves(log);
        supply.record("fish", "WIN", player, start + 5000L);
        supply.reset(2);
        supply.flushAndClose();

        SchoolSupply afterReset = new SchoolSupply(file);
        afterReset.load();
        assertEquals(2, afterReset.round());
        assertEquals(0L, afterReset.startedAt());
        assertEquals(0, afterReset.teamUsed("WIN", "fish"));
        assertEquals(0, afterReset.playerUsed(player, "fish"));
    }
}
