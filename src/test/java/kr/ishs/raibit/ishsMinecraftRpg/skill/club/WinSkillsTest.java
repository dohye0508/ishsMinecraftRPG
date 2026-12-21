package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.BuiltinSkills;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTier;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** skills/win.yml 과 WinSkills 의 연결, 순수 계산 검사 (서버 없이) */
class WinSkillsTest {

    /** 스킬 ID → 코드(또는 공용 earthquake)가 읽는 params 키 */
    private static final Map<String, List<String>> SKILL_PARAMS = Map.of(
            "shockwave", List.of("radius", "pulses", "interval-ticks", "damage", "launch-height", "sound", "sound-volume"),
            "cansat", List.of("launch-velocity", "min-air-seconds", "max-air-seconds", "landing-grace-seconds",
                    "slam-radius", "damage", "base-damage", "knockback-horizontal", "knockback-vertical",
                    "launch-sound", "slam-sound", "sound-volume", "trail-particle", "trail-particle-count",
                    "slam-particle", "slam-particle-count"),
            "momentum", List.of("distance", "dash-seconds", "horizontal-only", "hit-radius", "damage",
                    "knockback-horizontal", "knockback-vertical", "exit-speed", "sound",
                    "hit-sound", "sound-volume", "trail-particle", "trail-particle-count"));

    private static final Map<String, List<String>> PASSIVE_PARAMS = Map.of(
            "inertia", List.of("damage-multiplier", "turn-degrees", "steady-seconds"));

    private static final List<String> MESSAGES = List.of("cansat-launch", "cansat-slam", "cansat-victim",
            "momentum-hit", "momentum-victim");

    private static ClubSkillFile load(List<String> warnings) {
        return SkillConfig.parse("WIN", TestSupport.plugin(SkillConfig.pathFor("WIN")), SkillConfigTest.capture(warnings));
    }

    @Test
    void ymlLoadsWithoutWarningsAndEverySkillIsValid() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = load(warnings);
        assertTrue(warnings.isEmpty(), "" + warnings);

        SkillRegistry r = new SkillRegistry();
        BuiltinSkills.register(r); // 충격파는 공용 earthquake
        WinSkills.register(r);
        assertEquals(SKILL_PARAMS.keySet(), f.skills.keySet());
        for (SkillDef s : f.skills.values()) {
            assertNotNull(r.activeHandler(s.type), s.id + " type " + s.type);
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
        SkillDef shock = f.skills.get("shockwave");
        assertEquals("earthquake", shock.type);
        assertEquals(SkillTier.BASIC, shock.tier);
        assertEquals(5, shock.slot);
        SkillDef cansat = f.skills.get("cansat");
        assertEquals(SkillTier.SIGNATURE, cansat.tier);
        assertEquals(6, cansat.slot);
        assertTrue(cansat.params.has("base-damage"), "캔위성은 거점 피해 스킬");
        SkillDef momentum = f.skills.get("momentum");
        assertEquals(SkillTier.ULTIMATE, momentum.tier);
        assertEquals(7, momentum.slot);
        assertEquals(10, momentum.params.getTicks("dash-seconds", 0));

        SkillParams inertia = f.passives.get("inertia").params;
        assertEquals(0.8, inertia.getDouble("damage-multiplier", 0), "관성: 받는 피해 20% 감소");
    }

    @Test
    void inertiaCountsStillAndStraightMovementAsSteady() {
        // 똑바로 가거나 살짝 휘는 것은 튼 것이 아니다
        assertFalse(WinSkills.turned(1, 0, 1, 0, 25));
        assertFalse(WinSkills.turned(1, 0, 1, 0.3, 25), "약 17도");
        assertTrue(WinSkills.turned(1, 0, 0, 1, 25), "90도");
        assertTrue(WinSkills.turned(1, 0, -1, 0, 25), "뒤로");
        assertFalse(WinSkills.turned(0, 0, 1, 0, 25), "멈춰 있다가 출발");
        assertFalse(WinSkills.turned(0.2, 0, 0.001, 0.001, 25), "제자리 흔들림");

        WinSkills.Heading h = new WinSkills.Heading();
        WinSkills.track(h, 0.2, 0, 25, 1_000);
        WinSkills.track(h, 0.2, 0.01, 25, 1_050);
        assertTrue(WinSkills.steady(h.lastTurnMillis, 1_100, 1_000), "직선으로 가는 중");
        WinSkills.track(h, 0, 0.2, 25, 2_000);
        assertFalse(WinSkills.steady(h.lastTurnMillis, 2_500, 1_000), "방향을 튼 직후");
        WinSkills.track(h, 0, 0, 25, 2_600);
        assertTrue(WinSkills.steady(h.lastTurnMillis, 3_000, 1_000), "가만히 1초");
    }

    @Test
    void distanceToSegment() {
        Vector a = new Vector(0, 0, 0);
        Vector b = new Vector(10, 0, 0);
        assertEquals(1.5, WinSkills.distanceToSegment(new Vector(5, 0, 1.5), a, b), 1e-9);
        assertEquals(0.0, WinSkills.distanceToSegment(new Vector(3, 0, 0), a, b), 1e-9);
        assertEquals(2.0, WinSkills.distanceToSegment(new Vector(-2, 0, 0), a, b), 1e-9); // 시작점 뒤
        assertEquals(5.0, WinSkills.distanceToSegment(new Vector(13, 0, 4), a, b), 1e-9); // 끝점 너머
        assertEquals(5.0, WinSkills.distanceToSegment(new Vector(3, 0, 4), a, a), 1e-9);  // 길이 0
    }

    @Test
    void dashDirectionIsHorizontalUnitVector() {
        Vector d = WinSkills.dashDirection(new Vector(1, 1, 0), 0f, true);
        assertEquals(0, d.getY(), 1e-9);
        assertEquals(1, d.length(), 1e-9);
        assertEquals(1, d.getX(), 1e-9);

        // 똑바로 아래를 보면 yaw 방향 (yaw 0 = +Z, yaw 90 = -X)
        Vector down = WinSkills.dashDirection(new Vector(0, -1, 0), 90f, true);
        assertEquals(-1, down.getX(), 1e-9);
        assertEquals(0, down.getZ(), 1e-9);

        Vector free = WinSkills.dashDirection(new Vector(0, 3, 4), 0f, false);
        assertEquals(0.6, free.getY(), 1e-9);
        assertEquals(0.8, free.getZ(), 1e-9);
    }

    @Test
    void knockAwayPushesOutwardWithGivenStrength() {
        Vector v = WinSkills.knockAway(new Vector(0, 0, 0), new Vector(3, 5, 4), new Vector(1, 0, 0), 2.0, 0.6);
        assertEquals(1.2, v.getX(), 1e-9);
        assertEquals(1.6, v.getZ(), 1e-9);
        assertEquals(0.6, v.getY(), 1e-9);
        // 겹쳐 있으면 대체 방향
        Vector same = WinSkills.knockAway(new Vector(1, 0, 1), new Vector(1, 2, 1), new Vector(0, 0, -1), 1.0, 0.5);
        assertEquals(-1.0, same.getZ(), 1e-9);
        assertEquals(0.5, same.getY(), 1e-9);
    }
}
