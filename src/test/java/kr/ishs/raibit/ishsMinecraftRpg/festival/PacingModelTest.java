package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.*;

/**
 * 경기 속도 목표를 지금의 yml 값으로 검사한다. 비용·공급 제한·시간을 바꿔 목표가 깨지면 이 테스트가 실패한다.
 * 목표: 첫 특수 아이템 3~7분(보통 팀) · 손발이 맞는 팀도 12분 전에는 거점 정복 불가 · 최초 전설 18~24분 · 30분 안에 거점을 정복할 수 있는 동아리가 넷 이상.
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
    void bundledSettingsMeetEveryPacingTarget() {
        PacingModel.Report r = bundled();
        System.out.println(table(r));
        assertEquals(List.of(), PacingModel.problems(r), table(r));
        assertEquals(FestivalMatch.TEAMS, List.copyOf(r.firstSpecialTypical().keySet()), "여섯 동아리를 모두 계산한다");
        assertEquals(3, r.legendCoordinated().size(), "전설 셋을 모두 계산한다");
    }

    private static List<String> problemsWith(java.util.function.Consumer<YamlConfiguration> change) {
        YamlConfiguration q = TestSupport.plugin("festival-quests.yml");
        change.accept(q);
        return PacingModel.problems(model(q, TestSupport.plugin("festival.yml")).report());
    }

    @Test
    void theOldCheapEconomyBreaksTheTargets() {
        // Six club items for four raw iron, no limits on anything that costs something.
        List<String> old = problemsWith(q -> {
            ConfigurationSection all = q.getConfigurationSection("quests");
            for (String id : all.getKeys(false))
                if (!all.contains(id + ".limit.per-player")) all.set(id + ".limit", null);
            for (String id : List.of("win_can", "quasar_bucket", "tnt_rust", "plu_rocket", "logic_chip", "lottol_award"))
                q.createSection("quests." + id + ".cost", Map.of("RAW_IRON", 4));
        });
        assertTrue(old.stream().anyMatch(l -> l.contains("거점 정복 가능")), old.toString());
        assertTrue(old.stream().anyMatch(l -> l.contains("최초 완성")), old.toString());
        assertTrue(old.stream().anyMatch(l -> l.contains("혼자 다른 거점을 모두")), "특수 아이템만으로도 다섯 거점을 쓸어 담는 경우를 잡는다: " + old);
        assertTrue(old.stream().anyMatch(l -> l.contains("운이 가장 좋으면")), old.toString());
    }

    @Test
    void eachLeverIsWatched() {
        assertTrue(problemsWith(q -> q.set("quests.plu_rocket.limit.team-cooldown-seconds", 60))
                .stream().anyMatch(l -> l.startsWith("PLUTONIUM 거점 정복")), "특수 아이템 대기 시간");
        assertTrue(problemsWith(q -> q.set("quests.logic_chip.limit", null))
                .stream().anyMatch(l -> l.startsWith("LOGIC 운이 가장 좋으면")), "대기 시간이 없을 때");
        assertTrue(problemsWith(q -> q.set("quests.legend_park.limit.opens-at-minute", 5))
                .stream().anyMatch(l -> l.startsWith("legend_park 최초 완성")), "전설 조합 시각");
        assertTrue(problemsWith(q -> {
            for (String id : List.of("tnt_rust", "tnt_duck"))
                q.createSection("quests." + id + ".cost", Map.of("DIAMOND", 6));
        }).stream().anyMatch(l -> l.startsWith("TNT 첫 특수 아이템")), "특수 아이템 재료");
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
        assertTrue(PacingModel.problems(r).stream().anyMatch(l -> l.startsWith("legend_park 최초 완성 없음")), PacingModel.problems(r).toString());
    }
}
