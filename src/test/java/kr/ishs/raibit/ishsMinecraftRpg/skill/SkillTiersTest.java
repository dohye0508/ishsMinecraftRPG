package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 경기 시간으로 스킬 등급이 풀리는 계산 (config.yml 의 skills.tiers) */
class SkillTiersTest {

    private static final long MIN = 60_000L;

    @AfterEach
    void restoreDefaults() {
        SkillTiers.load(null, null);
    }

    @Test
    void shippedConfigUnlocksAtZeroTenAndTwentyMinutes() {
        List<String> warnings = new ArrayList<>();
        SkillTiers.load(TestSupport.plugin("config.yml").getConfigurationSection("skills"), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), "" + warnings);
        assertEquals(0, SkillTiers.of(SkillTier.BASIC).unlockMinutes());
        assertEquals(10, SkillTiers.of(SkillTier.SIGNATURE).unlockMinutes());
        assertEquals(20, SkillTiers.of(SkillTier.ULTIMATE).unlockMinutes());
        assertEquals(24, SkillTiers.ultimateWarningRadius());
        for (SkillTier t : SkillTier.values()) {
            assertFalse(SkillTiers.of(t).label().isBlank(), t + " label");
            assertConstant(SkillTiers.of(t).castSound());
            assertConstant(SkillTiers.of(t).unlockSound());
        }
    }

    @Test
    void unlocksFollowElapsedRoundTime() {
        SkillTiers.load(TestSupport.plugin("config.yml").getConfigurationSection("skills"), null);
        // 경기가 없거나 막 시작했을 때 (경과 0): 기본기만
        assertTrue(SkillTiers.unlocked(SkillTier.BASIC, 0));
        assertFalse(SkillTiers.unlocked(SkillTier.SIGNATURE, 0));
        assertFalse(SkillTiers.unlocked(SkillTier.ULTIMATE, 0));
        assertEquals(1, SkillTiers.stage(0));
        // 9분 59초: 아직 특수기 전
        assertFalse(SkillTiers.unlocked(SkillTier.SIGNATURE, 10 * MIN - 1000));
        assertEquals(1000, SkillTiers.millisLeft(SkillTier.SIGNATURE, 10 * MIN - 1000));
        assertEquals("0:01", SkillTiers.clock(1000));
        // 정확히 10분: 특수기
        assertTrue(SkillTiers.unlocked(SkillTier.SIGNATURE, 10 * MIN));
        assertEquals(2, SkillTiers.stage(10 * MIN));
        assertEquals("10:00", SkillTiers.clock(SkillTiers.millisLeft(SkillTier.ULTIMATE, 10 * MIN)));
        // 20분 이후: 모두
        assertTrue(SkillTiers.unlocked(SkillTier.ULTIMATE, 20 * MIN));
        assertEquals(3, SkillTiers.stage(45 * MIN));
        assertEquals(0, SkillTiers.millisLeft(SkillTier.ULTIMATE, 45 * MIN));
        // 등급이 없는 스킬(스태프 키트)은 언제나
        assertTrue(SkillTiers.unlocked(null, 0));
        assertEquals(0, SkillTiers.unlockMillis(null));
    }

    @Test
    void outOfOrderOrNegativeMinutesAreFixedWithAWarning() {
        List<String> warnings = new ArrayList<>();
        SkillTiers.load(SkillConfigTest.yaml(
                "tiers:",
                "  basic: { unlock-minutes: -2 }",
                "  signature: { unlock-minutes: 15 }",
                "  ultimate: { unlock-minutes: 5 }"), SkillConfigTest.capture(warnings));
        assertEquals(0, SkillTiers.of(SkillTier.BASIC).unlockMinutes());
        assertEquals(15, SkillTiers.of(SkillTier.SIGNATURE).unlockMinutes());
        assertEquals(15, SkillTiers.of(SkillTier.ULTIMATE).unlockMinutes(), "궁극기가 특수기보다 먼저 풀리지 않는다");
        assertEquals(2, warnings.size(), "" + warnings);
    }

    @Test
    void missingSectionUsesDefaults() {
        SkillTiers.load(SkillConfigTest.yaml("safe-zones: []"), null);
        assertEquals(10, SkillTiers.of(SkillTier.SIGNATURE).unlockMinutes());
        assertEquals(20, SkillTiers.of(SkillTier.ULTIMATE).unlockMinutes());
    }

    @Test
    void tierNamesParse() {
        assertEquals(SkillTier.BASIC, SkillTier.parse(" Basic "));
        assertEquals(SkillTier.ULTIMATE, SkillTier.parse("ultimate"));
        assertNull(SkillTier.parse("legendary"));
        assertNull(SkillTier.parse(null));
    }

    private static void assertConstant(String sound) {
        try {
            org.bukkit.Sound.class.getField(sound);
        } catch (NoSuchFieldException e) {
            throw new AssertionError("'" + sound + "' 은(는) Sound 이름이 아닙니다");
        }
    }
}
