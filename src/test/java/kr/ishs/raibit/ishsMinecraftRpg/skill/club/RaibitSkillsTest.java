package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillCooldowns;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit.RaibitMath;
import kr.ishs.raibit.ishsMinecraftRpg.skill.club.raibit.RaibitState;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.TerrainSafety;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RaibitSkillsTest {

    /** 기획에서 정한 스킬 ID → 핫바 칸 (같은 칸 공유) */
    private static final Map<String, Integer> SLOTS = Map.of(
            "tp", 4, "kick", 4,
            "freeze", 5, "input_hack", 5,
            "spectator", 6,
            "remote_control", 7, "backdoor", 7,
            "admin_mode", 8, "botnet", 8);
    private static final Map<String, String> TYPES = Map.of(
            "tp", RaibitSkills.TP, "kick", RaibitSkills.KICK, "freeze", RaibitSkills.FREEZE,
            "input_hack", RaibitSkills.INPUT_HACK, "spectator", RaibitSkills.SPECTATOR,
            "remote_control", RaibitSkills.REMOTE_CONTROL, "backdoor", RaibitSkills.BACKDOOR,
            "admin_mode", RaibitSkills.ADMIN_MODE, "botnet", RaibitSkills.BOTNET);
    private static final Map<String, String> PASSIVE_TYPES = Map.of(
            "admin_view", RaibitSkills.ADMIN_VIEW, "overclock", RaibitSkills.OVERCLOCK);

    private static YamlConfiguration yml() {
        return TestSupport.plugin("skills/raibit.yml");
    }

    private static ClubSkillFile load(List<String> warnings) {
        return SkillConfig.parse(RaibitSkills.CLUB, yml(), SkillConfigTest.capture(warnings));
    }

    @Test
    void ymlLoadsWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = load(warnings);
        assertTrue(warnings.isEmpty(), "" + warnings);
        assertEquals("RAIBIT", f.club);
    }

    @Test
    void everySkillIsDefinedWithValidFields() {
        ClubSkillFile f = load(new ArrayList<>());
        SkillRegistry r = new SkillRegistry();
        RaibitSkills.register(r);
        assertEquals(SLOTS.keySet(), f.skills.keySet(), "raibit.yml 의 스킬 목록");
        for (SkillDef s : f.skills.values()) {
            String where = "skills." + s.id;
            assertEquals(SLOTS.get(s.id), s.slot, where + ".slot");
            assertEquals(TYPES.get(s.id), s.type, where + ".type");
            assertNotNull(r.activeHandler(s.type), where + " type 미등록");
            assertFalse(s.name == null || s.name.isBlank() || s.name.equals(s.id), where + ".name");
            assertFalse(s.lore.isEmpty(), where + ".lore");
            assertNotNull(s.material, where + ".material");
            assertNull(s.tier, where + ".tier (스태프 키트는 해금 시간 없음)");
            assertTrue(s.mana > 0, where + ".mana");
            assertTrue(s.cooldown > 0, where + ".cooldown");
        }
    }

    @Test
    void isStaffKitAndSharedSlotsKeepFileOrder() {
        ClubSkillFile f = load(new ArrayList<>());
        assertTrue(f.staffKit, "raibit.yml 은 스태프 키트 (staff-kit: true)");
        // 같은 칸에서는 파일에 적은 순서로 전환한다 (등급이 없으므로)
        var slots = kr.ishs.raibit.ishsMinecraftRpg.skill.SkillLoadout.group(f.skills.values(), s -> true, false);
        assertEquals(List.of("tp", "kick"), slots.get(4).stream().map(s -> s.id).toList());
        assertEquals(List.of("freeze", "input_hack"), slots.get(5).stream().map(s -> s.id).toList());
        assertEquals(List.of("remote_control", "backdoor"), slots.get(7).stream().map(s -> s.id).toList());
        assertEquals(List.of("admin_mode", "botnet"), slots.get(8).stream().map(s -> s.id).toList());
    }

    @Test
    void everyPassiveIsDefinedWithValidFields() {
        ClubSkillFile f = load(new ArrayList<>());
        SkillRegistry r = new SkillRegistry();
        RaibitSkills.register(r);
        assertEquals(PASSIVE_TYPES.keySet(), f.passives.keySet(), "raibit.yml 의 패시브 목록");
        for (PassiveDef p : f.passives.values()) {
            assertEquals(PASSIVE_TYPES.get(p.id), p.type, "passives." + p.id + ".type");
            assertNotNull(r.passiveHandler(p.type), "passives." + p.id + " type 미등록");
            assertFalse(p.name == null || p.name.isBlank(), "passives." + p.id + ".name");
            assertFalse(p.lore.isEmpty(), "passives." + p.id + ".lore");
        }
    }

    /** 코드가 읽는 params 가 yml 에 모두 적혀 있어야 한다 (빠지면 기본값 + 콘솔 경고) */
    @Test
    void everyParamTheCodeReadsIsInYml() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = load(warnings);
        List<String> missing = new ArrayList<>();
        for (SkillDef s : f.skills.values()) check(s.type, s.params, "skills." + s.id, missing);
        for (PassiveDef p : f.passives.values()) check(p.type, p.params, "passives." + p.id, missing);
        assertTrue(missing.isEmpty(), "raibit.yml 에 빠진 params: " + missing);
        assertEquals(RaibitSkills.PARAMS.keySet().size(), TYPES.size() + PASSIVE_TYPES.size());
    }

    private static void check(String type, SkillParams params, String where, List<String> missing) {
        List<String> keys = RaibitSkills.PARAMS.get(type);
        assertNotNull(keys, type + " 의 params 목록이 RaibitSkills.PARAMS 에 없습니다");
        for (String k : keys) if (!params.has(k)) missing.add(where + ".params." + k);
    }

    @Test
    void yamlNumbersAreSane() {
        ClubSkillFile f = load(new ArrayList<>());
        for (SkillDef s : f.skills.values()) {
            for (String k : s.params.keys()) {
                Object v = yml().get("skills." + s.id + ".params." + k);
                if (v instanceof Number n) assertTrue(n.doubleValue() >= 0, "skills." + s.id + ".params." + k + " 는 0 이상");
            }
        }
        double cd = f.passives.get("overclock").params.getDouble("cooldown-multiplier", -1);
        double mana = f.passives.get("overclock").params.getDouble("mana-regen-multiplier", -1);
        assertTrue(cd > 0 && cd <= 1, "오버클럭 쿨타임 배율은 0~1");
        assertTrue(mana >= 1, "오버클럭 마나 재생 배율은 1 이상");
    }

    /** 코드가 보내는 동아리 문구 키가 모두 raibit.yml messages 에 있어야 한다 */
    @Test
    void everyMessageKeyUsedInCodeExists() throws IOException {
        ClubSkillFile f = load(new ArrayList<>());
        Pattern call = Pattern.compile("\\b(?:send|actionBar|message)\\((?:[^,()\"]+,\\s*)?\"([a-z0-9-]+)\"");
        List<Path> sources = new ArrayList<>();
        Path club = Path.of("src", "main", "java", "kr", "ishs", "raibit", "ishsMinecraftRpg", "skill", "club");
        sources.add(club.resolve("RaibitSkills.java"));
        try (Stream<Path> s = Files.list(club.resolve("raibit"))) {
            s.filter(p -> p.toString().endsWith(".java")).forEach(sources::add);
        }
        List<String> missing = new ArrayList<>();
        StringBuilder all = new StringBuilder();
        int found = 0;
        for (Path p : sources) {
            String code = Files.readString(p, StandardCharsets.UTF_8);
            all.append(code);
            Matcher m = call.matcher(code);
            while (m.find()) {
                found++;
                if (!f.hasMessage(m.group(1))) missing.add(m.group(1));
            }
        }
        assertTrue(found > 20, "문구 호출을 찾지 못했습니다 (" + found + ")");
        assertTrue(missing.isEmpty(), "raibit.yml messages 에 없는 키: " + missing);

        // 반대로 yml 에만 있고 코드가 쓰지 않는 문구(고쳐도 반영되지 않음)도 없어야 한다
        List<String> unused = new ArrayList<>();
        for (String key : yml().getConfigurationSection("messages").getKeys(false)) {
            if (!all.toString().contains("\"" + key + "\"")) unused.add(key);
        }
        assertTrue(unused.isEmpty(), "코드가 쓰지 않는 raibit.yml 문구: " + unused);
    }

    @Test
    void registeringTwiceFailsAndTypesArePrefixed() {
        SkillRegistry r = new SkillRegistry();
        RaibitSkills.register(r);
        for (String t : r.activeTypes()) assertTrue(t.startsWith("raibit_"), t);
        for (String t : r.passiveTypes()) assertTrue(t.startsWith("raibit_"), t);
        assertEquals(1, r.listeners().size());
        org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> RaibitSkills.register(r));
    }

    // ===== 순수 계산 =====

    /** 평지: y=63 이 바닥, 그 위는 빈 칸. walls 에 적은 (x,z) 기둥은 y=64~65 가 막힘 */
    private static TerrainSafety.Probe flat(int[]... walls) {
        return (x, y, z) -> {
            if (y <= 63) return TerrainSafety.Cell.SOLID;
            for (int[] w : walls) if (w[0] == x && w[1] == z && y <= 65) return TerrainSafety.Cell.SOLID;
            return TerrainSafety.Cell.PASSABLE;
        };
    }

    @Test
    void tpLandsBehindTarget() {
        // yaw 0 = +z 를 본다 → 등 뒤는 -z
        List<double[]> spots = RaibitMath.behindSpots(flat(), 0.5, 64, 0.5, 0f, 2, 1, -64, 4);
        assertFalse(spots.isEmpty());
        assertArrayEquals(new double[]{0.5, 64, -1.5}, spots.get(0), 1e-9);
    }

    @Test
    void tpPullsCloserWhenBlockedAndRefusesWalls() {
        // 2칸 뒤가 벽이면 더 가까운 칸
        List<double[]> spots = RaibitMath.behindSpots(flat(new int[]{0, -2}), 0.5, 64, 0.5, 0f, 2, 1, -64, 4);
        assertFalse(spots.isEmpty());
        assertArrayEquals(new double[]{0.5, 64, -0.5}, spots.get(0), 1e-9);
        // 뒤가 모두 벽이면 자리 없음
        assertTrue(RaibitMath.behindSpots(flat(new int[]{0, -2}, new int[]{0, -1}), 0.5, 64, 0.5, 0f, 2, 1, -64, 4).isEmpty());
    }

    @Test
    void tpNeverLandsOverLavaOrVoid() {
        TerrainSafety.Probe lava = (x, y, z) -> z < 0 ? (y == 63 ? TerrainSafety.Cell.DANGER
                : y < 63 ? TerrainSafety.Cell.SOLID : TerrainSafety.Cell.PASSABLE)
                : (y <= 63 ? TerrainSafety.Cell.SOLID : TerrainSafety.Cell.PASSABLE);
        assertTrue(RaibitMath.behindSpots(lava, 0.5, 64, 0.5, 0f, 2, 1, -64, 4).isEmpty());
        TerrainSafety.Probe cliff = (x, y, z) -> z < 0 ? TerrainSafety.Cell.PASSABLE
                : (y <= 63 ? TerrainSafety.Cell.SOLID : TerrainSafety.Cell.PASSABLE);
        assertTrue(RaibitMath.behindSpots(cliff, 0.5, 64, 0.5, 0f, 2, 1, -64, 4).isEmpty());
    }

    @Test
    void steerKeepsOnlyForwardComponent() {
        double[] fwd = RaibitMath.clampAlong(0.3, 0.3, 1, 0, 1.0);
        assertArrayEquals(new double[]{0.3, 0}, fwd, 1e-9);
        assertArrayEquals(new double[]{0, 0}, RaibitMath.clampAlong(-0.5, 0, 1, 0, 1.0), 1e-9);
        assertArrayEquals(new double[]{0.4, 0}, RaibitMath.clampAlong(2, 0, 1, 0, 0.4), 1e-9);
    }

    @Test
    void leashBlocksOnlyMovingFurtherOut() {
        assertTrue(RaibitMath.leashBlocks(3.0, 3.5, 3));
        assertFalse(RaibitMath.leashBlocks(4.0, 3.5, 3));  // 돌아오는 중
        assertFalse(RaibitMath.leashBlocks(1.0, 2.0, 3));  // 줄 안
    }

    @Test
    void randomSlotIsAlwaysDifferentAndInRange() {
        for (int cur = 0; cur < 9; cur++) {
            for (int r = 0; r < 8; r++) {
                int s = RaibitMath.randomOtherSlot(cur, r);
                assertNotEquals(cur, s);
                assertTrue(s >= 0 && s <= 8);
            }
        }
    }

    @Test
    void firstUnlockedFollowsFileOrderAndRoundTime() {
        kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTiers.load(null, null);
        SkillDef a = def("a", kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTier.SIGNATURE);
        SkillDef b = def("b", kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTier.BASIC);
        java.util.function.Predicate<SkillDef> start = d -> kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTiers.unlocked(d.tier, 0);
        java.util.function.Predicate<SkillDef> later = d -> kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTiers.unlocked(d.tier, 11 * 60_000L);
        assertEquals("b", RaibitMath.firstUnlocked(List.of(a, b), start).id, "경기 시작 직후에는 기본기");
        assertEquals("a", RaibitMath.firstUnlocked(List.of(a, b), later).id, "10분 뒤에는 파일 순서대로 특수기");
        assertNull(RaibitMath.firstUnlocked(List.of(a), start));
    }

    private static SkillDef def(String id, kr.ishs.raibit.ishsMinecraftRpg.skill.SkillTier tier) {
        return new SkillDef("LOGIC", id, "logic.yml", id, List.of(), Material.BOOK, 4, tier, 0, 0, "x",
                SkillParams.empty("t", null));
    }

    @Test
    void adminModeDropsCooldownsStartedDuringIt() {
        AtomicLong now = new AtomicLong(1_000_000);
        SkillCooldowns cd = new SkillCooldowns(now::get);
        UUID id = UUID.randomUUID();
        cd.start(id, "RAIBIT:tp", 4);          // 시작 전에 4초 남음
        RaibitState.ADMIN.put(id, new RaibitState.AdminSession(now.get(),
                Map.of("RAIBIT:tp", cd.remainingMillis(id, "RAIBIT:tp"), "RAIBIT:kick", 0L)));
        cd.setDisabled(id, true);
        now.addAndGet(1000);
        cd.start(id, "RAIBIT:tp", 6);          // 관리자 모드 중에 다시 씀
        cd.start(id, "RAIBIT:kick", 30);
        now.addAndGet(9000);                   // 10초 뒤 끝
        assertTrue(RaibitState.endAdmin(id, cd, now.get()));
        assertFalse(cd.isDisabled(id));
        assertEquals(0, cd.remainingMillis(id, "RAIBIT:kick"));
        assertEquals(0, cd.remainingMillis(id, "RAIBIT:tp"));
        assertFalse(RaibitState.endAdmin(id, cd, now.get()));
        assertEquals(1000, RaibitMath.cooldownExcess(3000, 4000, 2000));
        assertEquals(0, RaibitMath.cooldownExcess(1000, 4000, 2000));
    }
}
