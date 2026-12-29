package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClubScoreManagerAsyncTest {

    private final ClubScoreManager scores = ClubScoreManager.getInstance();
    private static String club;

    @BeforeAll
    static void loadClubs() {
        ClubConfig.load(TestSupport.plugin("clubs.yml"), null);
        club = ClubConfig.all().get(0).id;
    }

    @AfterEach
    void cleanUp() {
        scores.flushAndClose();
        scores.load(null);
    }

    @Test
    void coalescesAsyncScoreBurstAndWritesAtomically(@TempDir Path dir) {
        File file = dir.resolve("club-scores.yml").toFile();
        Path tmp = dir.resolve("club-scores.yml.tmp");
        scores.load(file);
        scores.enableAsyncSaves(Logger.getLogger("club-score-async-test"));

        assertTrue(scores.setScore(club, 0));
        for (int i = 1; i <= 100; i++) {
            assertTrue(scores.addScore(club, i));
        }
        assertEquals(5050, scores.getScore(club));

        scores.flushAndClose();
        assertTrue(Files.exists(file.toPath()));
        assertFalse(Files.exists(tmp));

        scores.load(file);
        assertEquals(5050, scores.getScore(club));
    }
}
