package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** 경기 시간 종료·운영진 종료 시 순위, 우승 판정, 초기화, 시간·점수 설정을 검사한다. */
class FestivalRoundTest {
    @TempDir Path dir;

    private final UUID win = UUID.randomUUID(), quasar = UUID.randomUUID(), tnt = UUID.randomUUID(),
            logic = UUID.randomUUID();

    private FestivalMatch running(Path file) {
        FestivalMatch m = new FestivalMatch(file);
        assertTrue(m.start(100, Map.of(win, "WIN", quasar, "QUASAR", tnt, "TNT", logic, "LOGIC"), Map.of(), 0));
        return m;
    }

    private static Map<String, FestivalMatch.Standing> byTeam(List<FestivalMatch.Standing> table) {
        Map<String, FestivalMatch.Standing> out = new HashMap<>();
        table.forEach(s -> out.put(s.team(), s));
        return out;
    }

    @Test
    void timeUpRanksByBaseHealthThenConquestsAndTiesShareARank() {
        FestivalMatch m = running(dir.resolve("festival.yml"));
        assertTrue(m.attack(win, "PLUTONIUM", Integer.MAX_VALUE)); // WIN conquers 1
        assertTrue(m.attack(quasar, "LOTTOL", Integer.MAX_VALUE)); // QUASAR conquers 1
        assertTrue(m.attack(win, "QUASAR", 30)); // QUASAR 70
        assertTrue(m.attack(quasar, "TNT", 30)); // TNT 70
        assertTrue(m.attack(tnt, "LOGIC", 50)); // LOGIC 50
        assertTrue(m.finish());
        assertFalse(m.finish(), "끝난 경기는 다시 끝낼 수 없다");

        var rank = byTeam(m.standings());
        assertEquals(1, rank.get("WIN").rank(), "거점 체력 100");
        assertEquals(2, rank.get("QUASAR").rank(), "체력 70에 정복 1이 TNT 보다 앞선다");
        assertEquals(3, rank.get("TNT").rank());
        assertEquals(4, rank.get("LOGIC").rank());
        // PLUTONIUM fell first, LOTTOL second: the base that held out longer ranks higher.
        assertEquals(5, rank.get("LOTTOL").rank());
        assertEquals(6, rank.get("PLUTONIUM").rank());
        assertEquals(List.of("WIN"), m.winners());
        assertEquals(FestivalMatch.Phase.FINISHED, m.phase());

        FestivalMatch tied = running(dir.resolve("tied.yml"));
        assertTrue(tied.finish());
        assertEquals(List.of("WIN", "QUASAR", "TNT", "LOGIC"), tied.winners(),
                "아무도 공격하지 않았으면 참가한 동아리 모두 공동 1위");
        assertEquals("WIN, QUASAR, TNT, LOGIC", tied.winner());
    }

    @Test
    void aClubNobodyJoinedNeverOutranksOneThatPlayed() {
        FestivalMatch m = new FestivalMatch(dir.resolve("festival.yml"));
        assertTrue(m.start(100, Map.of(win, "WIN", tnt, "TNT"), Map.of(), 0));
        assertTrue(m.attack(tnt, "WIN", 5)); // WIN 95
        assertTrue(m.attack(win, "TNT", Integer.MAX_VALUE)); // TNT 0, but its member is still in
        assertTrue(m.finish());
        assertEquals(List.of("WIN"), m.winners(), "공격받지 않은 빈 동아리의 거점(100)이 이기면 안 된다");
        var rank = byTeam(m.standings());
        assertEquals(2, rank.get("TNT").rank());
        for (String empty : List.of("QUASAR", "PLUTONIUM", "LOGIC", "LOTTOL")) {
            assertEquals(3, rank.get(empty).rank());
            assertEquals(0, rank.get(empty).members());
            assertEquals("참가자 없음", FestivalGame.describe(rank.get(empty)));
        }
    }

    @Test
    void lastClubStandingWinsEvenWithFewerConquestsAndTheRoundIsAwardedOnce() throws Exception {
        Path file = dir.resolve("festival.yml");
        FestivalMatch m = new FestivalMatch(file);
        assertTrue(m.start(100, Map.of(win, "WIN", tnt, "TNT"), Map.of(), 0));
        for (String empty : List.of("QUASAR", "PLUTONIUM", "LOGIC", "LOTTOL"))
            assertTrue(m.attack(tnt, empty, Integer.MAX_VALUE)); // TNT conquers four
        assertTrue(m.attack(win, "TNT", Integer.MAX_VALUE)); // WIN conquers one
        assertTrue(m.death(tnt));
        assertEquals(List.of("WIN"), m.winners());
        assertFalse(m.awarded());
        m.markAwarded();

        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertTrue(restored.awarded(), "재시작해도 점수를 두 번 주지 않는다");
        assertEquals(List.of("WIN"), restored.winners());
        assertEquals(List.of("WIN", "TNT"), restored.standings().stream().limit(2).map(FestivalMatch.Standing::team).toList());
    }

    @Test
    void endTimeSurvivesRestartAndCanBeChangedOnlyWhileRunning() throws Exception {
        Path file = dir.resolve("festival.yml");
        FestivalMatch m = new FestivalMatch(file);
        assertFalse(m.setEndsAt(123));
        long at = System.currentTimeMillis() + 30 * 60_000L;
        assertTrue(m.start(100, Map.of(win, "WIN"), Map.of(), at));
        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(at, restored.endsAt());
        assertTrue(restored.setEndsAt(0));
        assertEquals(0, restored.endsAt());
    }

    @Test
    void resetStartsTheNextRoundAndClearsOldMembersOnce() throws Exception {
        Path file = dir.resolve("festival.yml");
        FestivalMatch m = running(file);
        assertTrue(m.attack(win, "TNT", 40));
        assertTrue(m.finish());
        m.markAwarded();
        assertEquals(1, m.round());

        m.reset();
        assertEquals(FestivalMatch.Phase.WAITING, m.phase());
        assertEquals(2, m.round());
        assertTrue(m.winners().isEmpty());
        assertEquals(0, m.endsAt());
        assertNull(m.team(win));
        assertNull(m.conqueredBy("TNT"));
        assertEquals(4, m.pendingWipes());

        FestivalMatch restored = new FestivalMatch(file);
        restored.load();
        assertEquals(FestivalMatch.Phase.WAITING, restored.phase());
        assertEquals(2, restored.round());
        assertEquals(Set.of(win), restored.takeWipes(List.of(win, UUID.randomUUID())));
        assertFalse(restored.takeWipe(win), "한 번만 비운다");
        assertFalse(restored.takeWipe(UUID.randomUUID()));
        assertTrue(restored.start(100, Map.of(quasar, "QUASAR"), Map.of(), 0), "초기화한 뒤 새 경기를 시작할 수 있다");
        assertEquals(100, restored.hp("TNT"));

        FestivalMatch again = new FestivalMatch(file);
        again.load();
        assertEquals(3, again.pendingWipes(), "새 경기 중에도 아직 접속하지 않은 사람은 다음 접속 때 비운다");
        assertTrue(again.takeWipe(quasar));
        assertEquals("QUASAR", again.team(quasar), "비워도 새 경기 참가는 그대로");
    }

    @Test
    void roundsSavedBeforeThisChangeStillLoad() throws Exception {
        Path file = dir.resolve("old.yml");
        Files.writeString(file, """
                format: 1
                phase: FINISHED
                winner: WIN
                health: {WIN: 100, QUASAR: 0, TNT: 0, PLUTONIUM: 0, LOGIC: 0, LOTTOL: 0}
                conquests: {QUASAR: WIN, TNT: WIN, PLUTONIUM: WIN, LOGIC: WIN, LOTTOL: WIN}
                eliminated: []
                """);
        FestivalMatch m = new FestivalMatch(file);
        m.load();
        assertEquals(List.of("WIN"), m.winners());
        assertTrue(m.awarded(), "예전에 끝난 경기에 점수를 다시 주지 않는다");
        assertEquals(1, m.round());
    }

    @Test
    void timeLimitAndRankPointsAreReadAndChecked() {
        YamlConfiguration config = TestSupport.plugin("festival.yml");
        FestivalSettings settings = new FestivalSettings(config);
        assertTrue(settings.timeLimitMinutes > 0, "기본 설정에 경기 시간이 있다");
        assertEquals(FestivalMatch.TEAMS.size(), settings.rankPoints.size());
        for (int i = 1; i < settings.rankPoints.size(); i++)
            assertTrue(settings.rankPoints.get(i - 1) >= settings.rankPoints.get(i), "순위가 높을수록 점수가 같거나 많다");

        YamlConfiguration off = TestSupport.plugin("festival.yml");
        off.set("time-limit-minutes", 0);
        off.set("rank-points", List.of());
        FestivalSettings none = new FestivalSettings(off);
        assertEquals(0, none.timeLimitMinutes);
        assertTrue(none.rankPoints.isEmpty());

        for (Object[] bad : new Object[][] {
                {"time-limit-minutes", -5},
                {"time-limit-minutes", 2.5},
                {"rank-points", 100},
                {"rank-points", List.of(10, -1)},
                {"rank-points", List.of(1, 2, 3, 4, 5, 6, 7)},
        }) {
            YamlConfiguration broken = TestSupport.plugin("festival.yml");
            broken.set((String) bad[0], bad[1]);
            assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(broken), bad[0] + " = " + bad[1]);
        }
    }

    @Test
    void anOlderServerCopyWithoutTheNewKeysUsesTheBundledDefaults() {
        YamlConfiguration server = TestSupport.plugin("festival.yml");
        server.set("time-limit-minutes", null);
        server.set("rank-points", null);
        server.setDefaults(TestSupport.plugin("festival.yml"));
        FestivalSettings settings = new FestivalSettings(server);
        FestivalSettings bundled = new FestivalSettings(TestSupport.plugin("festival.yml"));
        assertEquals(bundled.timeLimitMinutes, settings.timeLimitMinutes);
        assertEquals(bundled.rankPoints, settings.rankPoints, "예전 festival.yml 이어도 동아리 점수를 준다");
    }

    @Test
    void clockShowsMinutesAndHours() {
        assertEquals("0:09", FestivalGame.clock(9));
        assertEquals("12:05", FestivalGame.clock(725));
        assertEquals("1:02:05", FestivalGame.clock(3725));
    }
}
