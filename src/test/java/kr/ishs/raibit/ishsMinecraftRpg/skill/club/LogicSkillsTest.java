package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTier;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** skills/logic.yml 과 LogicSkills 의 연결, 순수 계산 검사 (서버 없이) */
class LogicSkillsTest {

    /** 스킬 ID → 코드가 읽는 params 키 */
    private static final Map<String, List<String>> SKILL_PARAMS = Map.of(
            "logino_roulette", List.of("window-seconds", "outcomes", "sound", "sound-volume"),
            "formation_break", List.of("radius", "damage", "base-damage", "particle", "particle-count", "ring-particle",
                    "ring-particle-count", "sound", "sound-volume"),
            "reductio", List.of("seconds", "reflect-ratio", "sound", "sound-volume", "particle", "particle-count"));

    private static final Map<String, List<String>> PASSIVE_PARAMS = Map.of(
            "probability", List.of("chance-per-intel", "max-chance", "damage-multiplier", "particle", "particle-count"));

    private static final List<String> MESSAGES = List.of("roulette-result", "roulette-hit", "roulette-expired",
            "formation-cast", "formation-victim", "formation-no-target",
            "reductio-start", "reductio-reflect", "reductio-reflected", "reductio-end", "crit");

    private static ClubSkillFile load(List<String> warnings) {
        return SkillConfig.parse("LOGIC", TestSupport.plugin(SkillConfig.pathFor("LOGIC")), SkillConfigTest.capture(warnings));
    }

    @Test
    void ymlLoadsWithoutWarningsAndEverySkillIsValid() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = load(warnings);
        assertTrue(warnings.isEmpty(), "" + warnings);

        SkillRegistry r = new SkillRegistry();
        LogicSkills.register(r);
        assertEquals(SKILL_PARAMS.keySet(), f.skills.keySet());
        for (SkillDef s : f.skills.values()) {
            assertNotNull(r.activeHandler(s.type), s.id + " type " + s.type);
            assertTrue(s.type.startsWith("logic_"), s.id);
            assertNotNull(s.material, s.id);
            assertFalse(s.name.isBlank(), s.id);
            assertFalse(s.lore.isEmpty(), s.id);
            assertTrue(s.slot >= 5 && s.slot <= 8, s.id + " slot " + s.slot);
            assertNotNull(s.tier, s.id + " tier");
            assertTrue(s.mana >= 0 && s.cooldown > 0, s.id);
            for (String key : SKILL_PARAMS.get(s.id)) assertTrue(s.params.has(key), s.id + " params." + key);
        }
        assertEquals(PASSIVE_PARAMS.keySet(), f.passives.keySet());
        for (PassiveDef p : f.passives.values()) {
            assertNotNull(r.passiveHandler(p.type), p.id + " type " + p.type);
            assertFalse(p.name.isBlank(), p.id);
            for (String key : PASSIVE_PARAMS.get(p.id)) assertTrue(p.params.has(key), p.id + " params." + key);
        }
        for (String key : MESSAGES) assertTrue(f.hasMessage(key), "messages." + key);
    }

    @Test
    void specValuesMatchDesign() {
        ClubSkillFile f = load(new ArrayList<>());
        SkillDef roulette = f.skills.get("logino_roulette");
        assertEquals(SkillTier.BASIC, roulette.tier);
        assertEquals(5, roulette.slot);
        assertEquals(200, roulette.params.getTicks("window-seconds", 0));
        SkillDef formation = f.skills.get("formation_break");
        assertEquals(SkillTier.SIGNATURE, formation.tier);
        assertEquals(6, formation.slot);
        assertFalse(formation.hitEffects.isEmpty(), "진형 파괴는 약화 효과를 건다");
        assertTrue(formation.params.has("base-damage"), "진형 파괴는 거점 피해 스킬");
        SkillDef reductio = f.skills.get("reductio");
        assertEquals(SkillTier.ULTIMATE, reductio.tier);
        assertEquals(7, reductio.slot);
        assertEquals(1.0, reductio.params.getDouble("reflect-ratio", 0));
    }

    @Test
    void rouletteBonusIsCappedButZeroStillZeroes() {
        assertEquals(21, LogicSkills.boosted(7, 3, 26), 1e-9);
        assertEquals(20 + 26, LogicSkills.boosted(20, 3, 26), 1e-9, "늘어나는 양은 최대 26");
        assertEquals(0, LogicSkills.boosted(20, 0, 26), 1e-9);
        assertEquals(60, LogicSkills.boosted(20, 3, 0), 1e-9, "cap 0 이면 제한 없음");
    }

    @Test
    void rouletteOutcomesAreReadInOrderWithWeights() {
        List<LogicSkills.Outcome> outcomes = LogicSkills.readOutcomes(load(new ArrayList<>()).skills.get("logino_roulette").params);
        assertEquals(4, outcomes.size());
        double[] mult = {0, 1, 2, 3};
        double[] weight = {40, 25, 20, 15};
        for (int i = 0; i < 4; i++) {
            assertEquals(mult[i], outcomes.get(i).multiplier());
            assertEquals(weight[i], outcomes.get(i).weight());
            assertFalse(outcomes.get(i).label().isBlank());
        }
    }

    @Test
    void weightedPickFollowsCumulativeWeights() {
        List<LogicSkills.Outcome> o = List.of(
                new LogicSkills.Outcome("a", 0, 40, "a"),
                new LogicSkills.Outcome("b", 1, 25, "b"),
                new LogicSkills.Outcome("skip", 9, 0, "skip"),
                new LogicSkills.Outcome("c", 2, 20, "c"),
                new LogicSkills.Outcome("d", 3, 15, "d"));
        assertEquals("a", LogicSkills.pick(o, 0.0).id());
        assertEquals("a", LogicSkills.pick(o, 0.399).id());
        assertEquals("b", LogicSkills.pick(o, 0.40).id());
        assertEquals("b", LogicSkills.pick(o, 0.649).id());
        assertEquals("c", LogicSkills.pick(o, 0.65).id());
        assertEquals("d", LogicSkills.pick(o, 0.85).id());
        assertEquals("d", LogicSkills.pick(o, 0.999999).id());
        assertEquals("d", LogicSkills.pick(o, 1.0).id());
        assertNull(LogicSkills.pick(List.of(new LogicSkills.Outcome("z", 1, 0, "z")), 0.5));
        assertNull(LogicSkills.pick(List.of(), 0.5));

        // 많이 뽑으면 비율이 비중과 비슷해야 한다
        java.util.Random rnd = new java.util.Random(42);
        int[] counts = new int[4];
        int n = 100_000;
        for (int i = 0; i < n; i++) counts[(int) LogicSkills.pick(o, rnd.nextDouble()).multiplier()]++;
        assertEquals(0.40, counts[0] / (double) n, 0.01);
        assertEquals(0.25, counts[1] / (double) n, 0.01);
        assertEquals(0.20, counts[2] / (double) n, 0.01);
        assertEquals(0.15, counts[3] / (double) n, 0.01);
    }

    @Test
    void critChanceScalesWithIntelAndIsCapped() {
        assertEquals(0.0, LogicSkills.critChance(0, 0.5, 30), 1e-9);
        assertEquals(0.10, LogicSkills.critChance(20, 0.5, 30), 1e-9);
        assertEquals(0.30, LogicSkills.critChance(60, 0.5, 30), 1e-9);
        assertEquals(0.30, LogicSkills.critChance(500, 0.5, 30), 1e-9);
        assertEquals(0.0, LogicSkills.critChance(-5, 0.5, 30), 1e-9);

        SkillParams p = load(new ArrayList<>()).passives.get("probability").params;
        assertEquals(0.5, p.getDouble("chance-per-intel", 0));
        assertEquals(30, p.getDouble("max-chance", 0));
        assertEquals(1.5, p.getDouble("damage-multiplier", 0));
    }
}
