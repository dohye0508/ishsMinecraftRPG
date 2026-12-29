package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.*;

/**
 * 지금의 yml 값으로 모든 동아리가 특수 아이템과 전설을 만들 수 있는지, 시간 제한이 없는지 검사한다.
 */
class PacingModelTest {
    static final Set<String> ITEMS = TestSupport.plugin("items.yml").getConfigurationSection("items").getKeys(false);
    static final Set<String> STATIONS = TestSupport.plugin("npcs.yml").getConfigurationSection("npcs").getKeys(false);

    static PacingModel model(YamlConfiguration quests, YamlConfiguration festival) {
        List<SchoolQuests.Offer> offers = SchoolQuests.parse(quests, ITEMS, STATIONS);
        return PacingModel.of(SchoolQuests.recipes(offers), new FestivalSettings(festival), quests.getConfigurationSection("pacing"));
    }

    static PacingModel.Report bundled() {
        return model(TestSupport.plugin("festival-quests.yml"), TestSupport.plugin("festival.yml")).report();
    }

    private static String table(PacingModel.Report r) {
        StringBuilder out = new StringBuilder("\n동아리  첫(보통/맞는)  정복(맞는/보통)  전멸\n");
        for (String team : r.firstSpecialTypical().keySet())
            out.append(team).append("  ")
                    .append(PacingModel.clock(r.firstSpecialTypical().get(team))).append(" / ")
                    .append(PacingModel.clock(r.firstSpecialCoordinated().get(team))).append("  ")
                    .append(PacingModel.clock(r.conquestCoordinated().get(team))).append(" / ")
                    .append(PacingModel.clock(r.conquestTypical().get(team))).append(" 운 ")
                    .append(PacingModel.clock(r.conquestLucky().get(team))).append("  ")
                    .append(PacingModel.clock(r.sweepCoordinated().get(team))).append('\n');
        r.legendCoordinated().forEach((id, t) -> out.append(id).append(' ').append(PacingModel.clock(t)).append('\n'));
        return out.toString();
    }

    @Test
    void everyItemCanBeMade() {
        PacingModel.Report r = bundled();
        System.out.println(table(r));
        assertEquals(List.of(), PacingModel.problems(r), table(r));
        assertEquals(FestivalMatch.TEAMS, List.copyOf(r.firstSpecialTypical().keySet()), "여섯 동아리를 모두 계산한다");
        assertEquals(3, r.legendCoordinated().size(), "전설 셋을 모두 계산한다");
    }

    @Test
    void nothingWaitsForAClock() {
        assertEquals(0, new FestivalSettings(TestSupport.plugin("festival.yml")).timeLimitMinutes, "끝나는 시각이 없다");
        for (var o : SchoolQuests.parse(TestSupport.plugin("festival-quests.yml"), ITEMS, STATIONS)) {
            assertEquals(0, o.limit().opensAtMinute(), o.id() + " 는 처음부터 열려 있다");
            assertEquals(0, o.limit().teamCooldownSeconds(), o.id() + " 는 기다리지 않고 다시 받는다");
        }
    }

    @Test
    void waitingTimesStillWorkWhenAPlannerWritesThem() {
        int free = bundled().conquestTypical().get("PLUTONIUM");
        YamlConfiguration q = TestSupport.plugin("festival-quests.yml");
        for (String id : List.of("plu_rocket", "plu_craft")) q.createSection("quests." + id + ".limit", Map.of("team-cooldown-seconds", 150));
        q.set("quests.legend_park.limit.opens-at-minute", 20);
        PacingModel.Report r = model(q, TestSupport.plugin("festival.yml")).report();
        assertTrue(r.conquestTypical().get("PLUTONIUM") > free, "대기 시간을 적으면 거점 정복이 늦어진다");
        assertEquals(20 * 60, r.legendCoordinated().get("legend_park"));
    }

    @Test
    void aNewMaterialNeedsAGatherTime() {
        YamlConfiguration q = TestSupport.plugin("festival-quests.yml");
        q.set("quests.plu_rocket.cost.NETHERITE_SCRAP", 1);
        var e = assertThrows(IllegalArgumentException.class, () -> model(q, TestSupport.plugin("festival.yml")));
        assertTrue(e.getMessage().contains("NETHERITE_SCRAP"), e.getMessage());
        YamlConfiguration typo = TestSupport.plugin("festival-quests.yml");
        typo.set("pacing.gather-seconds.DIAMONDS", 10);
        assertThrows(IllegalArgumentException.class, () -> model(typo, TestSupport.plugin("festival.yml")));
    }

    @Test
    void planningDamageFollowsTheSiegeEffects() throws Exception {
        var config = TestSupport.plugin("festival.yml");
        // Effects no bundled item uses now, but a planner may still give to one.
        config.createSection("siege.logic_chip", Map.of("type", "GAMBLE", "outcomes", Map.of("0", 40, "100", 30, "250", 20, "500", 10)));
        config.createSection("siege.logic_pi", Map.of("type", "PERCENT", "percent", 31.4));
        config.createSection("siege.plu_craft", Map.of("type", "SWARM", "damage", 80, "per-member", 60, "max", 400, "radius", 10));
        FestivalSettings settings = new FestivalSettings(config);
        assertEquals(130, PacingModel.planned(settings.siege.get("logic_chip"), 6), "돌림판은 기댓값 (0.3×100 + 0.2×250 + 0.1×500)");
        assertEquals(500, PacingModel.planned(settings.siege.get("logic_chip"), 6, true), "운이 가장 좋으면 돌림판 최고 피해");
        assertEquals(130, PacingModel.planned(settings.siege.get("tnt_rust"), 6), "녹물은 1초 13 × 10초");
        assertEquals(400, PacingModel.planned(settings.siege.get("plu_craft"), 6), "모일수록 세지지만 최대 400");
        assertEquals(200, PacingModel.planned(settings.siege.get("plu_craft"), 2), "둘이면 80 + 60×2");
        PacingModel m = model(TestSupport.plugin("festival-quests.yml"), config);
        // Percentages first while the base is full: 314, then 215 of the 686 left, then the chip's 130.
        assertEquals(314 + 215 + 130, m.damage(Map.of("logic_pi", 2, "logic_chip", 1), 6));
        assertEquals(1000, m.damage(Map.of("plu_rocket", 7), 6), "체력보다 많이 깎지 않는다");
        assertEquals(1500, m.capacity(Map.of("plu_rocket", 10), 6), "여러 거점에 나눠 쓰는 피해는 한 거점 체력에 묶이지 않는다");
        assertEquals(314 + 500, m.capacity(Map.of("logic_pi", 1, "logic_chip", 1), 6), "여러 거점을 쓸어 담는 안전 검사는 돌림판 최고 결과로");
        assertEquals(500 + 500, m.damage(Map.of("logic_chip", 2), 6, true));
    }

    @Test
    void limitsBindTheSupply() {
        YamlConfiguration q = TestSupport.plugin("festival-quests.yml");
        q.createSection("quests.win_can.limit", Map.of("per-team", 8, "per-player", 2));
        PacingModel m = model(q, TestSupport.plugin("festival.yml"));
        assertFalse(m.feasible(3600, Map.of("win_can", 7), 3), "한 사람 2개, 세 명이면 여섯 개가 끝");
        assertTrue(m.feasible(3600, Map.of("win_can", 6), 3));
        assertTrue(m.feasible(3600, Map.of("win_can", 8), 6));
        assertFalse(m.feasible(3600, Map.of("win_can", 9), 6), "팀 한도");
        assertTrue(m.feasible(3600, Map.of("legend_park", 1), 6));
        assertFalse(m.feasible(3600, Map.of("legend_park", 2), 6), "전설은 한 경기에 하나");
    }

    @Test
    void theSlowestWayToAnItemIsTheOneCounted() {
        var offers = SchoolQuests.parse(TestSupport.plugin("festival-quests.yml"), ITEMS, STATIONS);
        assertEquals(Map.of("WHITE_WOOL", 1), SchoolQuests.recipes(offers).get("hanbi_shard").cost(),
                "다섯 개씩 받는 검정 양털이 아니라 하나씩 받는 흰 양털로 센다");
    }

    @Test
    void aLegendaryWithoutARecipeIsReportedNotSkipped() {
        YamlConfiguration q = TestSupport.plugin("festival-quests.yml");
        q.set("quests.legend_park", null);
        var r = model(q, TestSupport.plugin("festival.yml")).report();
        assertEquals(-1, r.legendCoordinated().get("legend_park"));
        assertTrue(PacingModel.problems(r).stream().anyMatch(l -> l.startsWith("legend_park 전설을")), PacingModel.problems(r).toString());
    }
}
