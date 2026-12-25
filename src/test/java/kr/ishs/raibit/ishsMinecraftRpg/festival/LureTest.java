package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.List;

/** 유인 장면(lure): 설정 검사, NPC가 걷는 시간표, 실제 설정으로 보상을 가져올 틈이 있는지. */
class LureTest {
    private static final String LINES = ", guarded: a, leaves: b, arrives: c, returns: d";

    private static Lure lure(String body) throws Exception {
        YamlConfiguration q = new YamlConfiguration();
        q.loadFromString("lure: {" + body + "}");
        return Lure.read(q, "quest");
    }

    @Test
    void everyConfiguredSceneLeavesTimeToTakeTheReward() {
        var offers = SchoolQuests.parse(
                TestSupport.plugin("festival-quests.yml"), PacingModelTest.ITEMS, PacingModelTest.STATIONS);
        SchoolQuests.checkLures(offers, new FestivalSettings(TestSupport.plugin("festival.yml")));
        var npcs = NpcConfig.parse(TestSupport.plugin("npcs.yml"), null);
        for (var o : offers) {
            if (o.lure() == null) continue;
            var npc = npcs.get(o.station());
            var route = o.lure().route(new Vector(npc.x, npc.y, npc.z));
            double length = Lure.length(route);
            int open = 0;
            for (int t = 0; t <= o.lure().awaySeconds(); t++) {
                Vector at = Lure.along(route, Lure.walked(t, o.lure().awaySeconds() - t, length));
                if (at.distance(Lure.center(o.lure().desk())) > Lure.SAFE_DISTANCE) open++;
            }
            double run = Lure.center(o.lure().pot()).distance(Lure.center(o.lure().desk())) / 4.3;
            assertTrue(open > run + 5, o.result() + ": 혼자서도 냄비에서 책장까지 갈 시간이 있어야 한다 (빈 시간 " + open + "초)");
        }
    }

    @Test
    void theNpcWalksOutWaitsAndIsHomeWhenTimeIsUp() {
        var route = List.of(new Vector(0, 0, 0), new Vector(9, 0, 0), new Vector(9, 0, 9));
        double length = Lure.length(route);
        assertEquals(18, length, 1e-9);
        assertEquals(new Vector(0, 0, 0), Lure.along(route, Lure.walked(0, 40, length)));
        assertEquals(new Vector(9, 0, 0), Lure.along(route, Lure.walked(2, 38, length)), "모퉁이를 지난다");
        assertEquals(new Vector(9, 0, 9), Lure.along(route, Lure.walked(20, 20, length)), "끝에서 기다린다");
        assertEquals(new Vector(9, 0, 0), Lure.along(route, Lure.walked(38, 2, length)), "같은 길로 돌아온다");
        assertEquals(new Vector(0, 0, 0), Lure.along(route, Lure.walked(41, -1, length)));
    }

    @Test
    void mistakesInTheSettingsAreReportedInsteadOfMakingAnImpossibleQuest() throws Exception {
        String ok = "pot: [20, 0, 0], desk: [0, 0, 0], path: [[19, 0, 0]], away-seconds: 40" + LINES;
        assertEquals(40, lure(ok).awaySeconds());
        for (String bad : List.of(
                ok.replace("path: [[19, 0, 0]]", "path: []"),
                ok.replace("[[19, 0, 0]]", "[[4, 0, 0]]"),
                ok.replace("pot: [20, 0, 0]", "pot: [20, 0]"),
                ok.replace("pot: [20, 0, 0]", "pot: [0, 0, 0]"),
                ok.replace("away-seconds: 40", "away-seconds: 3"),
                ok.replace("leaves: b, ", ""),
                ok + ", typo: 1"))
            assertThrows(IllegalArgumentException.class, () -> lure(bad), bad);
    }

    @Test
    void aSceneDeletedFromTheServerFileDoesNotComeBackFromTheBundledDefaults() {
        YamlConfiguration server = new YamlConfiguration();
        server.set("quests.changbong_club_piece.npc", "lee_changbong");
        server.setDefaults(TestSupport.plugin("festival-quests.yml"));
        assertNull(Lure.read(server.getConfigurationSection("quests.changbong_club_piece"), "changbong_club_piece"));
    }
}
