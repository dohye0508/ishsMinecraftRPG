package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/** 경기 시작 시각이 저장되고, 경기 중에만 남아 있는지 검사한다. */
class RoundStartTest {
    @TempDir Path dir;

    @Test
    void roundStartIsSavedAndOnlyKnownWhileRunning() throws Exception {
        Path file = dir.resolve("festival.yml");
        FestivalMatch m = new FestivalMatch(file);
        assertEquals(0, m.startedAt(), "대기 중에는 0");
        UUID id = UUID.randomUUID();
        long before = System.currentTimeMillis();
        assertTrue(m.start(100, Map.of(id, "WIN"), Map.of(), before + 30 * 60_000L));
        long started = m.startedAt();
        assertTrue(started >= before && started <= System.currentTimeMillis());

        // /축제 시간 은 끝나는 시각만 바꾼다
        assertTrue(m.setEndsAt(started + 5 * 60_000L));
        assertEquals(started, m.startedAt());

        // 서버를 다시 켜도 시작 시각이 남는다
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(started, restored.startedAt());

        // 예전 기록(시작 시각 없음)은 불러온 시각부터 센다
        restored.rememberStart(started + 1);
        assertEquals(started, restored.startedAt(), "이미 있으면 바꾸지 않는다");

        assertTrue(restored.finish());
        assertEquals(0, restored.startedAt(), "끝난 경기는 0");
        restored.reset();
        assertEquals(0, restored.startedAt());
        FestivalMatch afterReset = new FestivalMatch(file);
        afterReset.load();
        assertEquals(0, afterReset.startedAt());
    }

    @Test
    void roundsSavedBeforeTheStartWasRecordedCountFromLoad() throws Exception {
        Path file = dir.resolve("old.yml");
        FestivalMatch m = new FestivalMatch(file);
        assertTrue(m.start(100, Map.of(UUID.randomUUID(), "TNT"), Map.of(), 0));
        // 예전 형식으로 저장된 것처럼 started-at 을 지운다
        var yaml = YamlConfiguration.loadConfiguration(file.toFile());
        yaml.set("started-at", null);
        yaml.save(file.toFile());
        FestivalMatch old = new FestivalMatch(file);
        old.load();
        assertEquals(0, old.startedAt());
        old.rememberStart(123_000L);
        assertEquals(123_000L, old.startedAt());
    }
}
