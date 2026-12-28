package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.*;

/** 학교 의뢰의 경기별 공급 제한(열리는 시각, 팀 대기, 팀·개인 횟수)과 저장·초기화를 검사한다. */
class SchoolSupplyTest {
    @TempDir Path dir;

    private static final long START = 1_000_000_000L, MIN = 60_000L;
    private final UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();

    private static SchoolSupply.Limit limit(String yaml) {
        YamlConfiguration q = new YamlConfiguration();
        try {
            q.loadFromString(yaml);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return SchoolSupply.Limit.read(q, "quest");
    }

    private SchoolSupply started(Path file) {
        SchoolSupply s = new SchoolSupply(file);
        s.begin(1, START);
        return s;
    }

    @Test
    void limitsAreReadAndCheckedLikeOtherPlannerNumbers() {
        assertEquals(SchoolSupply.Limit.NONE, limit("cost: {COAL: 1}"), "limit 이 없으면 제한 없음");
        assertTrue(limit("cost: {COAL: 1}").none());
        assertEquals(new SchoolSupply.Limit(12, 240, 8, 2),
                limit("limit: {opens-at-minute: 12, team-cooldown-seconds: 240, per-team: 8, per-player: 2}"));
        assertEquals(new SchoolSupply.Limit(0, 90, 0, 0), limit("limit: {team-cooldown-seconds: 90}"));
        for (String bad : List.of(
                "limit: 3",
                "limit: {per-team: -1}",
                "limit: {per-team: 2.5}",
                "limit: {team-cooldown-seconds: 3601}",
                "limit: {cooldown: 60}",
                "limit: {per-team: many}"))
            assertThrows(IllegalArgumentException.class, () -> limit(bad), bad);
    }

    @Test
    void teamCooldownIsSharedByTheTeamButNotByOtherTeams() {
        SchoolSupply s = started(dir.resolve("supply.yml"));
        var cd = new SchoolSupply.Limit(0, 240, 0, 0);
        assertTrue(s.check("lab_report", cd, "TNT", a, START + MIN).allowed());
        s.record("lab_report", "TNT", a, START + MIN);

        var teammate = s.check("lab_report", cd, "TNT", b, START + 2 * MIN);
        assertEquals(SchoolSupply.Block.TEAM_COOLDOWN, teammate.block(), "같은 팀원도 함께 기다린다");
        assertEquals(3 * MIN, teammate.waitMillis());
        assertTrue(s.check("lab_report", cd, "WIN", c, START + 2 * MIN).allowed(), "다른 팀은 따로 센다");
        assertTrue(s.check("pond_sample", cd, "TNT", b, START + 2 * MIN).allowed(), "다른 자원은 따로 센다");
        assertTrue(s.check("lab_report", cd, "TNT", b, START + 5 * MIN).allowed(), "대기 시간이 지나면 다시 받는다");
    }

    @Test
    void teamAndPlayerCapsCountTheWholeRound() {
        SchoolSupply s = started(dir.resolve("supply.yml"));
        var capped = new SchoolSupply.Limit(0, 0, 3, 2);
        s.record("cat_pawprint", "WIN", a, START);
        s.record("cat_pawprint", "WIN", a, START);
        var mine = s.check("cat_pawprint", capped, "WIN", a, START);
        assertEquals(SchoolSupply.Block.PLAYER_CAP, mine.block(), "한 사람은 두 번까지");
        assertEquals(2, mine.playerUsed());
        assertTrue(s.check("cat_pawprint", capped, "WIN", b, START).allowed(), "다른 팀원은 아직 받을 수 있다");
        s.record("cat_pawprint", "WIN", b, START);
        var team = s.check("cat_pawprint", capped, "WIN", c, START);
        assertEquals(SchoolSupply.Block.TEAM_CAP, team.block(), "팀 전체는 세 번까지");
        assertEquals(3, team.teamUsed());
        assertEquals(0, team.playerUsed());
    }

    @Test
    void gatedQuestsOpenMinutesAfterTheRoundStartsAndStayShutBetweenRounds() {
        SchoolSupply s = new SchoolSupply(dir.resolve("supply.yml"));
        var gate = new SchoolSupply.Limit(12, 0, 1, 0);
        assertEquals(SchoolSupply.Block.NOT_OPEN, s.check("pond_shard", gate, "WIN", a, START).block(), "경기 전에는 닫혀 있다");
        assertEquals(-1, s.elapsedSeconds(START));

        s.begin(1, START);
        var early = s.check("pond_shard", gate, "WIN", a, START + 10 * MIN);
        assertEquals(SchoolSupply.Block.NOT_OPEN, early.block());
        assertEquals(2 * MIN, early.waitMillis());
        assertEquals(600, s.elapsedSeconds(START + 10 * MIN));
        assertTrue(s.check("pond_shard", gate, "WIN", a, START + 12 * MIN).allowed());
        assertTrue(s.check("anything", SchoolSupply.Limit.NONE, "WIN", a, START).allowed(), "제한 없는 의뢰는 바로 된다");
    }

    @Test
    void countsSurviveARestartAndAResetStartsTheNextRoundFromZero() throws Exception {
        Path file = dir.resolve("state/supply.yml");
        SchoolSupply s = started(file);
        var limit = new SchoolSupply.Limit(0, 240, 8, 2);
        s.record("office_stamp", "LOTTOL", a, START + MIN);
        s.record("office_stamp", "LOTTOL", b, START + 6 * MIN);

        SchoolSupply restored = new SchoolSupply(file);
        restored.load();
        restored.follow(1, true, START + 7 * MIN);
        assertEquals(START, restored.startedAt(), "재시작해도 경기 시작 시각이 그대로");
        assertEquals(2, restored.teamUsed("LOTTOL", "office_stamp"));
        assertEquals(1, restored.playerUsed(a, "office_stamp"));
        assertEquals(SchoolSupply.Block.TEAM_COOLDOWN,
                restored.check("office_stamp", limit, "LOTTOL", c, START + 7 * MIN).block(), "대기 시간도 이어진다");

        // /축제 초기화: the next round starts with nothing used and gated quests shut until it starts.
        restored.reset(2);
        assertEquals(0, restored.teamUsed("LOTTOL", "office_stamp"));
        assertEquals(0, restored.playerUsed(a, "office_stamp"));
        assertTrue(restored.check("office_stamp", limit, "LOTTOL", c, START + 7 * MIN).allowed());
        assertEquals(SchoolSupply.Block.NOT_OPEN,
                restored.check("legend_park", new SchoolSupply.Limit(20, 0, 1, 0), "LOTTOL", c, START + 30 * MIN).block());

        SchoolSupply afterReset = new SchoolSupply(file);
        afterReset.load();
        assertEquals(2, afterReset.round());
        assertEquals(0, afterReset.teamUsed("LOTTOL", "office_stamp"), "초기화한 기록이 저장된다");
        assertEquals(0, afterReset.startedAt());
    }

    @Test
    void aPaidRewardWaitsForItsTeamThroughARestartAndIsHandedOverOnce() throws Exception {
        Path file = dir.resolve("supply.yml");
        SchoolSupply s = started(file);
        assertThrows(IllegalStateException.class, () -> s.claim("changbong_club_piece", "TNT"), "재료를 내지 않으면 받을 것이 없다");
        s.record("changbong_club_piece", "TNT", a, START);
        assertEquals(0, s.unclaimed("WIN", "changbong_club_piece"), "다른 팀은 가져갈 수 없다");

        SchoolSupply restored = new SchoolSupply(file);
        restored.load();
        restored.follow(1, true, START + MIN);
        assertEquals(1, restored.unclaimed("TNT", "changbong_club_piece"), "재시작해도 낸 재료가 남는다");
        restored.claim("changbong_club_piece", "TNT");
        // Another quest's record must not forget the claim.
        restored.record("school_ramen", "TNT", b, START + MIN);

        SchoolSupply again = new SchoolSupply(file);
        again.load();
        assertEquals(0, again.unclaimed("TNT", "changbong_club_piece"), "재시작으로 두 번 받을 수 없다");
        assertEquals(1, again.teamUsed("TNT", "changbong_club_piece"));
        assertThrows(IllegalStateException.class, () -> again.claim("changbong_club_piece", "TNT"));
        again.reset(2);
        again.record("changbong_club_piece", "TNT", a, START);
        assertEquals(1, again.unclaimed("TNT", "changbong_club_piece"), "새 경기는 가져간 기록도 0에서 센다");
    }

    @Test
    void aCountThatCannotBeSavedDoesNotTakeEffect() throws Exception {
        Path folder = dir.resolve("state");
        SchoolSupply s = new SchoolSupply(folder.resolve("supply.yml"));
        s.begin(1, START);
        // Replace the state folder with a plain file so every save fails.
        try (var files = java.nio.file.Files.list(folder)) {
            for (Path f : files.toList()) java.nio.file.Files.delete(f);
        }
        java.nio.file.Files.delete(folder);
        java.nio.file.Files.writeString(folder, "not a folder");
        assertThrows(IllegalStateException.class, () -> s.record("office_stamp", "TNT", a, START));
        assertEquals(0, s.teamUsed("TNT", "office_stamp"), "저장하지 못한 기록은 반영하지 않는다 (보상도 주지 않는다)");
        assertTrue(s.check("office_stamp", new SchoolSupply.Limit(0, 270, 8, 0), "TNT", a, START).allowed());

        assertThrows(IllegalStateException.class, () -> s.reset(2));
        assertEquals(2, s.round(), "초기화는 저장에 실패해도 메모리의 기록을 비운다");
        assertEquals(0, s.startedAt());
    }

    @Test
    void countsFromAnotherRoundAreDroppedAndANewRoundStartsClean() throws Exception {
        Path file = dir.resolve("supply.yml");
        SchoolSupply s = started(file);
        s.record("school_ramen", "LOGIC", a, START);

        // The server missed the reset (state from round 1, match now in round 3): nothing carries over.
        SchoolSupply later = new SchoolSupply(file);
        later.load();
        later.follow(3, false, START + 60 * MIN);
        assertEquals(3, later.round());
        assertEquals(0, later.teamUsed("LOGIC", "school_ramen"));
        assertEquals(0, later.startedAt(), "기다리는 경기에는 시작 시각이 없다");

        // A round that was already running when this was first installed opens its gates from now.
        SchoolSupply upgraded = new SchoolSupply(dir.resolve("new.yml"));
        upgraded.follow(5, true, START);
        assertEquals(START, upgraded.startedAt());

        later.record("school_ramen", "LOGIC", a, START + 61 * MIN);
        later.begin(3, START + 62 * MIN);
        assertEquals(0, later.teamUsed("LOGIC", "school_ramen"), "/축제 시작 은 새 경기를 0에서 센다");
        assertEquals(START + 62 * MIN, later.startedAt());
    }

    @Test
    void aLimitDeletedFromTheServerFileDoesNotComeBackFromTheBundledDefaults() {
        YamlConfiguration bundled = new YamlConfiguration(), server = new YamlConfiguration();
        for (String quest : List.of("gone", "partly"))
            bundled.createSection("quests." + quest + ".limit", Map.of("opens-at-minute", 12, "per-team", 1));
        server.set("quests.gone.npc", "teacher");
        server.set("quests.partly.limit.opens-at-minute", 12);
        server.setDefaults(bundled);
        var quests = server.getConfigurationSection("quests");
        assertTrue(SchoolSupply.Limit.read(quests.getConfigurationSection("gone"), "gone").none());
        var partly = SchoolSupply.Limit.read(quests.getConfigurationSection("partly"), "partly");
        assertEquals(12, partly.opensAtMinute());
        assertEquals(0, partly.perTeam(), "지운 항목만 제한이 없어진다");
    }

    @Test
    void aOnceAMatchItemIsGoneForEveryTeamUntilTheNextRound() {
        SchoolSupply s = new SchoolSupply(dir.resolve("legend.yml"));
        s.begin(1, START);
        var limit = new SchoolSupply.Limit(20, 0, 0, 0, 1);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        long late = START + 21 * MIN;
        assertTrue(s.check("legend_park", limit, "TNT", a, late).allowed());
        s.record("legend_park", "TNT", a, late);
        assertEquals(SchoolSupply.Block.MATCH_CAP, s.check("legend_park", limit, "WIN", b, late).block());
        assertEquals(SchoolSupply.Block.MATCH_CAP, s.check("legend_park", limit, "TNT", a, late).block());
        assertTrue(s.check("legend_wisdom", limit, "WIN", b, late).allowed(), "다른 전설은 그대로 남아 있다");
        s.begin(2, late);
        assertTrue(s.check("legend_park", limit, "WIN", b, late + 21 * MIN).allowed(), "새 경기에서는 다시 하나");
    }
}
