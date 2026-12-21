package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** skills/tnt.yml 이 코드와 맞는지, TNT 계산 함수가 맞는지 */
class TntSkillsTest {

    private static ClubSkillFile load() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("TNT", TestSupport.plugin("skills/tnt.yml"), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), "tnt.yml 로드 경고: " + warnings);
        return f;
    }

    static void assertSkill(ClubSkillFile f, SkillRegistry r, String id, String type, int level, double mana, double cooldown,
                            String... params) {
        SkillDef s = f.skills.get(id);
        assertNotNull(s, f.file + " 에 skills." + id + " 가 없습니다");
        assertEquals(type, s.type);
        assertNotNull(r.activeHandler(s.type), s.type + " 핸들러가 등록되지 않았습니다");
        assertFalse(s.name.isBlank(), id + " name");
        assertFalse(s.lore.isEmpty(), id + " lore");
        assertNotNull(s.material, id + " material");
        assertTrue(s.slot >= 5 && s.slot <= 8, id + " slot 은 5~8: " + s.slot);
        assertEquals(level, s.unlockLevel, id + " unlock-level");
        assertEquals(mana, s.mana, 1e-9, id + " mana");
        assertEquals(cooldown, s.cooldown, 1e-9, id + " cooldown");
        assertParams(s.params, id, params);
    }

    static void assertPassive(ClubSkillFile f, SkillRegistry r, String id, String type, String... params) {
        PassiveDef p = f.passives.get(id);
        assertNotNull(p, f.file + " 에 passives." + id + " 가 없습니다");
        assertEquals(type, p.type);
        assertNotNull(r.passiveHandler(p.type), p.type + " 핸들러가 등록되지 않았습니다");
        assertFalse(p.name.isBlank(), id + " name");
        assertFalse(p.lore.isEmpty(), id + " lore");
        assertTrue(p.unlockLevel >= 1, id + " unlock-level");
        assertParams(p.params, id, params);
    }

    static void assertParams(SkillParams params, String id, String... keys) {
        for (String k : keys) assertTrue(params.has(k), id + " params." + k + " 가 없습니다");
    }

    static void assertMessages(ClubSkillFile f, String... keys) {
        for (String k : keys) assertTrue(f.hasMessage(k), f.file + " messages." + k + " 가 없습니다");
    }

    @Test
    void ymlDefinesEverySkillWithValidFields() {
        ClubSkillFile f = load();
        SkillRegistry r = new SkillRegistry();
        TntSkills.register(r);

        assertEquals(3, f.skills.size());
        assertSkill(f, r, "fireball", "tnt_fireball", 1, 20, 5,
                "speed", "radius", "damage-base", "damage-per-intel", "sound", "sound-volume");
        assertSkill(f, r, "smoke", "tnt_smoke", 10, 35, 20,
                "range", "radius", "duration-seconds", "pulse-seconds", "effect-seconds",
                "effects.blindness.type", "effects.blindness.level", "effects.darkness.type", "effects.darkness.level",
                "particle", "particle-count", "sound", "sound-volume");
        assertSkill(f, r, "chain_reaction", "tnt_chain_reaction", 25, 70, 70,
                "range", "explosions", "interval-seconds", "radius", "damage-base", "damage-per-intel",
                "particle", "particle-count", "sound", "sound-volume");

        assertEquals(1, f.passives.size());
        assertPassive(f, r, "reagent", "tnt_reagent", "duration-multiplier");

        assertMessages(f, "smoke-cast", "chain-cast");

        SkillParams smoke = f.skills.get("smoke").params;
        assertEquals("BLINDNESS", smoke.getString("effects.blindness.type", ""));
        assertEquals("DARKNESS", smoke.getString("effects.darkness.type", ""));
        assertEquals(1.5, f.passives.get("reagent").params.getDouble("duration-multiplier", 0), 1e-9);
    }

    @Test
    void reagentScalesDuration() {
        assertEquals(150, TntSkills.scaleDuration(100, 1.5));
        assertEquals(100, TntSkills.scaleDuration(100, 1.0));
        assertEquals(2, TntSkills.scaleDuration(1, 1.5));
        assertEquals(1, TntSkills.scaleDuration(1, 0.1)); // 1틱 이상 유지
        assertEquals(100, TntSkills.scaleDuration(100, 0)); // 잘못된 배율은 그대로
    }

    @Test
    void smokePulsesCoverDuration() {
        assertEquals(12, TntSkills.pulseCount(120, 10)); // 6초, 0.5초 간격
        assertEquals(1, TntSkills.pulseCount(0, 10));
        assertEquals(2, TntSkills.pulseCount(11, 10));
    }
}
