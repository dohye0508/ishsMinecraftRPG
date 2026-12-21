package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlutoniumSkillsTest {

    private static final Map<String, Set<String>> SKILLS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> PASSIVES = new LinkedHashMap<>();

    static {
        SKILLS.put("heavy_armor", Set.of("seconds", "resistance-level", "slowness-level", "sound", "sound-volume",
                "particle", "particle-count", "particle-spread"));
        SKILLS.put("turret", Set.of("duration-seconds", "shot-interval-seconds", "range", "damage",
                "block", "muzzle-height", "label-height", "beam-particle", "beam-spacing", "place-sound", "shot-sound",
                "sound-volume"));
        SKILLS.put("reactor", Set.of("countdown-seconds", "radius", "damage", "base-damage", "warn-radius",
                "countdown-particle", "ring-points", "countdown-sound", "sound-volume", "explosion-particle",
                "explosion-particle-count", "explosion-particle-spread", "explosion-sound", "explosion-sound-volume"));
        PASSIVES.put("plu_day", Set.of("month", "day", "damage-multiplier", "speed-level", "speed-refresh-seconds"));
    }

    @Test
    void ymlDefinesEverySkillAndPassive() {
        ClubSkillFile f = QuasarPlutoniumTestSupport.load("PLUTONIUM");
        QuasarPlutoniumTestSupport.checkSkills(f, PlutoniumSkills::register, SKILLS);
        QuasarPlutoniumTestSupport.checkPassives(f, PlutoniumSkills::register, PASSIVES);
    }

    @Test
    void turretBlockIsABlockMaterial() {
        ClubSkillFile f = QuasarPlutoniumTestSupport.load("PLUTONIUM");
        Material m = Material.getMaterial(f.skills.get("turret").params.getString("block", ""));
        assertNotNull(m, "turret params.block 이 블록 이름이 아닙니다");
    }

    @Test
    void codeReadsOnlyParamsListedInYml() throws IOException {
        Set<String> all = new HashSet<>();
        SKILLS.values().forEach(all::addAll);
        PASSIVES.values().forEach(all::addAll);
        QuasarPlutoniumTestSupport.codeReadsOnlyListedParams("PlutoniumSkills.java", all);
    }

    @Test
    void codeMessagesExistInYml() throws IOException {
        QuasarPlutoniumTestSupport.codeMessagesExist("PlutoniumSkills.java", QuasarPlutoniumTestSupport.load("PLUTONIUM"));
    }

    @Test
    void damageFormula() {
        // 스탯 비례 피해는 max 를 넘지 않는다
        assertEquals(6 + 1.5 * 2, kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams.scaledValue(6, 1.5, 2, 20), 1e-9);
        assertEquals(20, kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams.scaledValue(6, 1.5, 100, 20), 1e-9);
    }

    @Test
    void pluDayIsSeptemberFourth() {
        assertTrue(PlutoniumSkills.isPluDay(LocalDate.of(2026, 9, 4), 9, 4));
        assertTrue(PlutoniumSkills.isPluDay(LocalDate.of(2031, 9, 4), 9, 4));
        assertFalse(PlutoniumSkills.isPluDay(LocalDate.of(2026, 9, 5), 9, 4));
        assertFalse(PlutoniumSkills.isPluDay(LocalDate.of(2026, 4, 9), 9, 4));
    }

    @Test
    void pluDayReadsDateFromParams() {
        SkillParams p = new SkillParams(SkillConfigTest.yaml("month: 12", "day: 25"), "test", null);
        assertTrue(PlutoniumSkills.isPluDay(p, LocalDate.of(2026, 12, 25)));
        assertFalse(PlutoniumSkills.isPluDay(p, LocalDate.of(2026, 9, 4)));
    }
}
