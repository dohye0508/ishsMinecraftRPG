package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTier;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static kr.ishs.raibit.ishsMinecraftRpg.skill.club.TntSkillsTest.assertMessages;
import static kr.ishs.raibit.ishsMinecraftRpg.skill.club.TntSkillsTest.assertPassive;
import static kr.ishs.raibit.ishsMinecraftRpg.skill.club.TntSkillsTest.assertSkill;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** skills/lottol.yml 이 코드와 맞는지, LOTTOL 계산 함수가 맞는지 */
class LottolSkillsTest {

    @Test
    void ymlDefinesEverySkillWithValidFields() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("LOTTOL", TestSupport.plugin("skills/lottol.yml"), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), "lottol.yml 로드 경고: " + warnings);
        SkillRegistry r = new SkillRegistry();
        LottolSkills.register(r);

        assertEquals(3, f.skills.size());
        assertSkill(f, r, "photosynthesis", "lottol_photosynthesis", SkillTier.BASIC, 6,
                "heal", "regen-seconds", "regen-level", "particle", "particle-count", "sound", "sound-volume");
        assertSkill(f, r, "vampirism", "lottol_vampirism", SkillTier.SIGNATURE, 7,
                "drain-radius", "damage", "drain-heal-ratio", "drain-particle", "base-damage",
                "duration-seconds", "lifesteal-ratio", "sound", "sound-volume");
        assertSkill(f, r, "mitosis", "lottol_mitosis", SkillTier.ULTIMATE, 8,
                "radius", "heal", "regen-seconds", "regen-level", "enemy-effect-seconds", "enemy-effects.poison.type",
                "particle", "particle-count", "sound", "sound-volume");

        assertEquals(1, f.passives.size());
        assertPassive(f, r, "regeneration", "lottol_regeneration",
                "idle-seconds", "interval-seconds", "heal-percent", "particle", "particle-count");

        assertMessages(f, "photosynthesis-healed", "vampirism-start", "vampirism-heal", "vampirism-end",
                "mitosis-cast", "mitosis-received", "vampirism-drain", "mitosis-victim");
        assertEquals(1, r.listeners().size());
    }

    @Test
    void lifestealIsRatioOfDamage() {
        assertEquals(3.0, LottolSkills.lifesteal(10, 0.3), 1e-9);
        assertEquals(0.0, LottolSkills.lifesteal(-5, 0.3), 1e-9);
        assertEquals(0.0, LottolSkills.lifesteal(10, 0), 1e-9);
    }

    @Test
    void regenerationWaitsForIdleThenHealsEveryInterval() {
        LottolSkills.RegenClock c = new LottolSkills.RegenClock();
        long idle = 5000;
        assertTrue(c.tick(0, idle, 3), "피해 기록이 없으면 바로 회복");
        c.lastDamagedMillis = 1000;
        // 피해 뒤 5초 동안은 회복 없음
        for (long t = 2000; t < 6000; t += 1000) assertFalse(c.tick(t, idle, 3), "t=" + t);
        assertTrue(c.tick(6000, idle, 3), "5초가 지나면 바로 회복");
        assertFalse(c.tick(7000, idle, 3));
        assertFalse(c.tick(8000, idle, 3));
        assertTrue(c.tick(9000, idle, 3), "그 뒤 3초마다");
        c.lastDamagedMillis = 9500;
        assertFalse(c.tick(10000, idle, 3), "다시 맞으면 기다림");
        assertTrue(c.tick(14500, idle, 3));
    }
}
