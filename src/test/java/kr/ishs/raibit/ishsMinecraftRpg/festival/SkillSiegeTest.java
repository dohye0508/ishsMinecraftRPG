package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

/** 스킬 거점 피해 한도(skill-base-damage)와 경기 시작 시각(스킬 해금 기준)을 검사한다. */
class SkillSiegeTest {
    @TempDir Path dir;

    private static YamlConfiguration planner() {
        return YamlConfiguration.loadConfiguration(Path.of("configs", "ishsMinecraftRpg", "festival.yml").toFile());
    }

    @Test
    void shippedLimitsKeepOnePlayerFarFromTakingABaseInAMinute() {
        FestivalSettings s = new FestivalSettings(planner());
        assertTrue(s.skillBaseMaxPerHit > 0 && s.skillBasePerMinute > 0, "스킬 거점 피해가 켜져 있다");
        assertTrue(s.skillBaseMaxPerHit <= s.skillBasePerMinute);
        // 한 사람이 스킬만으로 1분에 줄 수 있는 피해는 거점 체력의 1/5 이하: 최소 5분은 걸린다
        assertTrue(s.skillBasePerMinute * 5 <= s.health,
                "per-player-per-minute " + s.skillBasePerMinute + " 은 core-health " + s.health + " 의 20% 이하");
        // 특수 아이템이 주된 공격 수단: 스킬 한 번은 거점 체력의 5% 이하 (특수 아이템은 한 번에 5~50)
        assertTrue(s.skillBaseMaxPerHit * 20 <= s.health, "max-per-hit " + s.skillBaseMaxPerHit + " 은 거점 체력의 5% 이하");
    }

    @Test
    void settingsRejectAPerMinuteCapThatCouldDropABase() {
        var cfg = planner();
        cfg.set("skill-base-damage.per-player-per-minute", cfg.getInt("core-health"));
        assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(cfg));
        var big = planner();
        big.set("skill-base-damage.max-per-hit", big.getInt("skill-base-damage.per-player-per-minute") + 1);
        assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(big), "한 번이 1분 한도보다 클 수 없다");
        var off = planner();
        off.set("skill-base-damage.per-player-per-minute", 0);
        assertEquals(0, new FestivalSettings(off).skillBasePerMinute, "0 이면 스킬 거점 피해를 끈다");
        var missing = planner();
        missing.set("skill-base-damage", null);
        assertEquals(0, new FestivalSettings(missing).skillBasePerMinute, "항목이 없으면 꺼짐");
    }

    @Test
    void rollingMinuteLimitCutsHitsAndRecovers() {
        SkillSiegeLimit limit = new SkillSiegeLimit();
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        long t = 1_000_000;
        assertEquals(3, limit.allowed(a, 3, 5, 10, 60_000, t));
        assertEquals(5, limit.allowed(a, 9, 5, 10, 60_000, t), "한 번은 max-per-hit 까지");
        limit.record(a, 3, t);
        limit.record(a, 3, t + 10_000);
        limit.record(a, 3, t + 20_000);
        assertEquals(1, limit.allowed(a, 3, 5, 10, 60_000, t + 30_000), "1분 동안 9 를 줬으면 1 만 남는다");
        limit.record(a, 1, t + 30_000);
        assertEquals(0, limit.allowed(a, 3, 5, 10, 60_000, t + 40_000), "한도를 다 썼다");
        assertEquals(3, limit.allowed(b, 3, 5, 10, 60_000, t + 40_000), "다른 사람은 따로 센다");
        assertEquals(3, limit.allowed(a, 3, 5, 10, 60_000, t + 60_001), "첫 피해가 1분 지나면 그만큼 다시 생긴다");
        assertEquals(7, limit.used(a, 60_000, t + 60_001), "남은 기록 3 + 3 + 1");
        limit.clear();
        assertEquals(0, limit.used(a, 60_000, t + 60_001));
        assertEquals(0, limit.allowed(a, 3, 5, 0, 60_000, t), "한도 0 은 꺼짐");
    }

    @Test
    void oneSkillUserNeedsMoreThanFiveMinutesForAFullBase() {
        FestivalSettings s = new FestivalSettings(planner());
        SkillSiegeLimit limit = new SkillSiegeLimit();
        UUID a = UUID.randomUUID();
        int hp = s.health;
        long now = 0;
        // 방어 태세(hit-cooldown-seconds)마다 한 번씩, 쉬지 않고 스킬을 맞힌다고 가정
        long step = Math.max(1, s.hitCooldownSeconds) * 1000L;
        while (hp > 0 && now < 3_600_000) {
            int dealt = limit.allowed(a, s.skillBaseMaxPerHit, s.skillBaseMaxPerHit, s.skillBasePerMinute,
                    FestivalSiege.SKILL_WINDOW_MILLIS, now);
            limit.record(a, dealt, now);
            hp -= dealt;
            now += step;
        }
        assertTrue(now > 5 * 60_000L, "거점 " + s.health + " 을 혼자 스킬로 무너뜨리는 데 " + now / 1000 + "초");
    }

    @Test
    void roundStartIsSavedAndOnlyCountsWhileRunning() throws Exception {
        Path file = dir.resolve("festival.yml");
        FestivalMatch m = new FestivalMatch(file);
        assertEquals(0, m.elapsedMillis(System.currentTimeMillis()), "대기 중에는 0");
        UUID id = UUID.randomUUID();
        long before = System.currentTimeMillis();
        assertTrue(m.start(100, Map.of(id, "WIN"), Map.of(), before + 30 * 60_000L));
        long started = m.startedAt();
        assertTrue(started >= before && started <= System.currentTimeMillis());
        assertEquals(10 * 60_000L, m.elapsedMillis(started + 10 * 60_000L));

        // /축제 시간 은 끝나는 시각만 바꾼다
        assertTrue(m.setEndsAt(started + 5 * 60_000L));
        assertEquals(started, m.startedAt());

        // 서버를 다시 켜도 시작 시각이 남는다
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(started, restored.startedAt());
        assertEquals(15 * 60_000L, restored.elapsedMillis(started + 15 * 60_000L));

        // 예전 기록(시작 시각 없음)은 불러온 시각부터 센다
        restored.rememberStart(started + 1);
        assertEquals(started, restored.startedAt(), "이미 있으면 바꾸지 않는다");

        assertTrue(restored.finish());
        assertEquals(0, restored.elapsedMillis(started + 25 * 60_000L), "끝난 경기는 0 (기본기만)");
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
        assertEquals(0, old.elapsedMillis(System.currentTimeMillis()), "모르면 0 분 (기본기만)");
        old.rememberStart(123_000L);
        assertEquals(123_000L, old.startedAt());
    }
}
