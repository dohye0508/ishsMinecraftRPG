package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.quasar.WarpPath;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety.Cell;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class QuasarSkillsTest {

    private static final Map<String, Set<String>> SKILLS = new LinkedHashMap<>();
    private static final Map<String, Set<String>> PASSIVES = new LinkedHashMap<>();

    static {
        SKILLS.put("starlight", Set.of("range", "damage", "particle", "particle-spacing",
                "sound", "hit-sound", "sound-volume"));
        SKILLS.put("warp", Set.of("distance", "min-distance", "max-drop", "step", "particle", "particle-count",
                "particle-spread", "sound", "sound-volume"));
        SKILLS.put("meteor", Set.of("range", "area-radius", "count", "duration-seconds", "fall-seconds", "fall-height",
                "fall-slant", "impact-radius", "damage", "base-damage", "trail-particle", "trail-spacing",
                "impact-particle", "impact-particle-count", "impact-particle-spread", "start-sound", "impact-sound",
                "sound-volume"));
        PASSIVES.put("lens", Set.of("min-distance", "max-distance", "particle", "points", "particle-count",
                "particle-spread", "column-extra-height"));
    }

    @Test
    void ymlDefinesEverySkillAndPassive() {
        ClubSkillFile f = QuasarPlutoniumTestSupport.load("QUASAR");
        QuasarPlutoniumTestSupport.checkSkills(f, QuasarSkills::register, SKILLS);
        QuasarPlutoniumTestSupport.checkPassives(f, QuasarSkills::register, PASSIVES);
    }

    @Test
    void codeReadsOnlyParamsListedInYml() throws IOException {
        Set<String> all = new HashSet<>();
        SKILLS.values().forEach(all::addAll);
        PASSIVES.values().forEach(all::addAll);
        QuasarPlutoniumTestSupport.codeReadsOnlyListedParams("QuasarSkills.java", all);
    }

    @Test
    void codeMessagesExistInYml() throws IOException {
        QuasarPlutoniumTestSupport.codeMessagesExist("QuasarSkills.java", QuasarPlutoniumTestSupport.load("QUASAR"));
    }

    @Test
    void damageFormula() {
        // 스탯 비례 피해는 max 를 넘지 않는다
        assertEquals(6 + 1.5 * 2, kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams.scaledValue(6, 1.5, 2, 20), 1e-9);
        assertEquals(20, kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams.scaledValue(6, 1.5, 100, 20), 1e-9);
    }

    @Test
    void randomPointsStayInsideDisc() {
        for (int i = 0; i <= 10; i++) {
            for (int j = 0; j <= 10; j++) {
                double[] p = QuasarSkills.randomInDisc(6, i / 10.0, j / 10.0);
                assertTrue(Math.hypot(p[0], p[1]) <= 6 + 1e-9);
            }
        }
    }

    // ===== 워프 경로 =====

    /** y=0 이하가 땅인 평지. 원하는 칸만 바꿔 쓴다 */
    private static final class Terrain implements TerrainSafety.Probe {
        final Map<String, Cell> cells = new HashMap<>();

        Terrain set(int x, int y, int z, Cell c) {
            cells.put(x + "," + y + "," + z, c);
            return this;
        }

        Terrain wall(int x, int fromY, int toY) {
            for (int y = fromY; y <= toY; y++) for (int z = -3; z <= 3; z++) set(x, y, z, Cell.SOLID);
            return this;
        }

        @Override
        public Cell at(int x, int y, int z) {
            Cell c = cells.get(x + "," + y + "," + z);
            if (c != null) return c;
            return y <= 0 ? Cell.SOLID : Cell.PASSABLE;
        }
    }

    private static final double EYE = 1.62;
    private static final int MIN_Y = -64;

    /** 발 (0.5, 1, 0.5) 에 서서 +x 로 수평으로 볼 때 */
    private static WarpPath.Spot warpEast(TerrainSafety.Probe t, double dy) {
        return WarpPath.find(t, 0.5, 1 + EYE, 0.5, 1, dy, 0, 15, EYE, 0.25, 1.5, MIN_Y, 4);
    }

    @Test
    void flatGroundWarpsFullDistance() {
        WarpPath.Spot s = warpEast(new Terrain(), 0);
        assertNotNull(s);
        assertEquals(15, s.x());
        assertEquals(1, s.y());
    }

    @Test
    void wallStopsWarp() {
        WarpPath.Spot s = warpEast(new Terrain().wall(6, 1, 5), 0);
        assertNotNull(s);
        assertTrue(s.x() < 6, "벽을 통과하면 안 됩니다: " + s);
    }

    @Test
    void lookingSlightlyDownLandsOnGround() {
        WarpPath.Spot s = warpEast(new Terrain(), -0.2);
        assertNotNull(s);
        assertEquals(1, s.y(), "바닥 위에 서야 합니다: " + s);
        assertTrue(s.x() >= 7, "바닥에 닿는 곳 근처까지 가야 합니다: " + s);
    }

    @Test
    void lavaDestinationIsSkipped() {
        Terrain t = new Terrain();
        for (int x = 10; x <= 16; x++) t.set(x, 0, 0, Cell.DANGER);
        WarpPath.Spot s = warpEast(t, 0);
        assertNotNull(s);
        assertTrue(s.x() < 10, "용암 위에 내리면 안 됩니다: " + s);
    }

    @Test
    void highDropDestinationIsSkipped() {
        Terrain t = new Terrain();
        // x >= 8 은 깊은 구덩이 (바닥 없음 → 공허)
        for (int x = 8; x <= 20; x++) for (int y = MIN_Y; y <= 0; y++) t.set(x, y, 0, Cell.PASSABLE);
        WarpPath.Spot s = warpEast(t, 0);
        assertNotNull(s);
        assertTrue(s.x() < 8, "높은 낭떠러지로 내리면 안 됩니다: " + s);
    }

    @Test
    void lowCeilingNeedsTwoBlocks() {
        Terrain t = new Terrain();
        // x = 2~15 는 천장이 낮아(y=2 막힘) 서 있을 수 없다. 눈 높이(y=2)도 막혀 그 앞에서 멈춘다
        for (int x = 2; x <= 15; x++) t.set(x, 2, 0, Cell.SOLID);
        WarpPath.Spot s = warpEast(t, 0);
        assertNull(s, "1.5블록보다 먼 곳에 설 곳이 없으면 워프하지 않습니다: " + s);
    }
}
