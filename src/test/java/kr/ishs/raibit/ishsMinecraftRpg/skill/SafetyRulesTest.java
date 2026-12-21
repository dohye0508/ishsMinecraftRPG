package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TempGameMode;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety.Cell;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 안전 구역, 지형 안전 판정, 임시 게임모드 저장 형식 */
class SafetyRulesTest {

    @AfterEach
    void restoreDefaults() {
        MapConfig.load(TestSupport.plugin("config.yml"));
    }

    // ===== 안전 구역 =====

    @Test
    void safeZoneContainsBothCornersInclusive() {
        SafeZone z = new SafeZone("a", "world", 10, 0, 10, 0, 5, 0);
        assertTrue(z.contains("world", 0, 0, 0));
        assertTrue(z.contains("world", 10.9, 5.9, 10.9), "큰 쪽 블록도 포함");
        assertFalse(z.contains("world", 11.0, 1, 1));
        assertFalse(z.contains("world", -0.1, 1, 1));
        assertFalse(z.contains("world_nether", 1, 1, 1), "다른 월드");
        assertTrue(new SafeZone("b", null, 0, 0, 0, 1, 1, 1).contains("any", 0.5, 0.5, 0.5), "world 생략 = 모든 월드");
    }

    @Test
    void safeZonesParseAndBadEntriesWarn() {
        List<String> warnings = new ArrayList<>();
        List<Map<?, ?>> raw = new ArrayList<>();
        Map<String, Object> good = new HashMap<>();
        good.put("name", "lobby");
        good.put("corner1", Map.of("x", 1, "y", 2, "z", 3));
        good.put("corner2", Map.of("x", -1, "y", 10, "z", 30));
        raw.add(good);
        raw.add(Map.of("name", "broken", "corner1", Map.of("x", 1)));
        List<SafeZone> zones = SafeZone.parseList(raw, SkillConfigTest.capture(warnings));
        assertEquals(1, zones.size());
        assertEquals(-1, zones.get(0).minX);
        assertEquals(30, zones.get(0).maxZ);
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("broken"));
    }

    @Test
    void configYmlZonesAndAuthAreaAreSafe() {
        List<String> warnings = new ArrayList<>();
        MapConfig.load(TestSupport.plugin("config.yml"), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), "" + warnings);
        // 곰솔제: 스킬은 어디서나 쓸 수 있다. 따로 정한 안전 구역은 없고 학교 보호는 축제 PvP 규칙이 맡는다
        assertTrue(MapConfig.safeZones.isEmpty(), "config.yml 에 기본 안전 구역이 없어야 합니다");
        assertEquals(30.0, MapConfig.controlImmunitySeconds);
        assertEquals(4, MapConfig.controlMaxDrop);

        // 인증 대기소는 목록에 없어도 안전 구역
        assertTrue(MapConfig.isSafeZone("world", MapConfig.authX + 3, 100, MapConfig.authZ - 3));
        // 맵 경계 밖 아무 곳
        assertFalse(MapConfig.isSafeZone("world", 100000, 0, 100000));
    }

    @Test
    void staffAreImmuneOnlyWhileTheyAreNotPlayingInARunningMatch() {
        assertTrue(SkillTargets.immune(true, false), "진행만 하는 운영진은 맞지 않는다");
        assertFalse(SkillTargets.immune(true, true), "선수로 뛰는 OP 는 다른 선수와 똑같이 맞는다");
        assertFalse(SkillTargets.immune(false, false));
        assertFalse(SkillTargets.immune(false, true));
    }

    // ===== 지형 안전 =====

    /** 기본은 공기, y=0 이 바닥인 평지. 원하는 칸만 바꿔 쓴다 */
    private static final class Terrain implements TerrainSafety.Probe {
        final Map<String, Cell> cells = new HashMap<>();
        int groundY = 0;

        Terrain set(int x, int y, int z, Cell c) {
            cells.put(x + "," + y + "," + z, c);
            return this;
        }

        @Override
        public Cell at(int x, int y, int z) {
            Cell c = cells.get(x + "," + y + "," + z);
            if (c != null) return c;
            return y <= groundY ? Cell.SOLID : Cell.PASSABLE;
        }
    }

    private static final int MIN_Y = -64;

    @Test
    void flatGroundIsSafe() {
        Terrain t = new Terrain();
        assertTrue(TerrainSafety.isSafeMove(t, 0.5, 1, 0.5, 1, 0, MIN_Y, 4));
    }

    @Test
    void lavaOrFireAheadIsUnsafe() {
        assertFalse(TerrainSafety.isSafeMove(new Terrain().set(1, 1, 0, Cell.DANGER), 0.5, 1, 0.5, 1, 0, MIN_Y, 4), "발 높이 불");
        assertFalse(TerrainSafety.isSafeMove(new Terrain().set(1, 0, 0, Cell.DANGER), 0.5, 1, 0.5, 1, 0, MIN_Y, 4), "바닥이 용암");
    }

    @Test
    void dropsUpToMaxAreAllowedButHigherAreNot() {
        Terrain fourDown = new Terrain();
        for (int y = 0; y >= -3; y--) fourDown.set(1, y, 0, Cell.PASSABLE); // x=1 은 y=-4 가 바닥 → 4칸 낙차
        assertTrue(TerrainSafety.isSafeMove(fourDown, 0.5, 1, 0.5, 0.6, 0, MIN_Y, 4));

        Terrain fiveDown = new Terrain();
        for (int y = 0; y >= -4; y--) fiveDown.set(1, y, 0, Cell.PASSABLE); // 5칸 낙차
        assertFalse(TerrainSafety.isSafeMove(fiveDown, 0.5, 1, 0.5, 0.6, 0, MIN_Y, 4));
    }

    @Test
    void voidIsUnsafeAndWaterIsSafeLanding() {
        Terrain voidEdge = new Terrain();
        voidEdge.groundY = MIN_Y - 100; // 바닥 없음
        assertFalse(TerrainSafety.isSafeMove(voidEdge, 0.5, MIN_Y + 2, 0.5, 1, 0, MIN_Y, 4));

        Terrain pool = new Terrain();
        for (int y = 0; y >= -3; y--) pool.set(1, y, 0, Cell.PASSABLE);
        pool.set(1, -4, 0, Cell.WATER);
        for (int y = -5; y >= -10; y--) pool.set(1, y, 0, Cell.PASSABLE);
        assertTrue(TerrainSafety.isSafeMove(pool, 0.5, 1, 0.5, 0.6, 0, MIN_Y, 4));
    }

    @Test
    void wallsJustBlockAndStandingStillIsSafe() {
        Terrain wall = new Terrain().set(1, 1, 0, Cell.SOLID).set(1, 2, 0, Cell.SOLID);
        assertTrue(TerrainSafety.isSafeMove(wall, 0.5, 1, 0.5, 1, 0, MIN_Y, 4));
        assertTrue(TerrainSafety.isSafeMove(new Terrain().set(0, 0, 0, Cell.DANGER), 0.5, 1, 0.5, 0, 0, MIN_Y, 4), "수평 이동 없음");
    }

    @Test
    void looksFurtherAheadForFasterPushes() {
        Terrain cliffAt3 = new Terrain();
        for (int y = 0; y >= -10; y--) cliffAt3.set(3, y, 0, Cell.PASSABLE);
        assertTrue(TerrainSafety.isSafeMove(cliffAt3, 0.5, 1, 0.5, 1, 0, MIN_Y, 4), "1블록만 움직이면 절벽에 닿지 않음");
        assertFalse(TerrainSafety.isSafeMove(cliffAt3, 0.5, 1, 0.5, 3, 0, MIN_Y, 4), "3블록 밀리면 절벽");
    }

    // ===== 임시 게임모드 저장 형식 =====

    @Test
    void savedLocationRoundTrips() {
        String text = TempGameMode.encode("world", 1.5, -61.0, 300.25, 90f, -10f);
        TempGameMode.Saved s = TempGameMode.decode(text);
        assertEquals(new TempGameMode.Saved("world", 1.5, -61.0, 300.25, 90f, -10f), s);
        assertNull(TempGameMode.decode("broken"));
        assertNull(TempGameMode.decode(";1;2;3;4;5"));
        assertNull(TempGameMode.decode(null));
    }
}
