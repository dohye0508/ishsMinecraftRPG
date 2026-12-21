package kr.ishs.raibit.ishsMinecraftRpg.skill.club;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.skill.ClubSkillFile;
import kr.ishs.raibit.ishsMinecraftRpg.skill.PassiveDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfig;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillConfigTest;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillDef;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillParams;
import kr.ishs.raibit.ishsMinecraftRpg.skill.SkillRegistry;
import org.bukkit.Particle;
import org.bukkit.Sound;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * QUASAR / PLUTONIUM 테스트가 함께 쓰는 yml 검사. 수치 자체는 기획팀이 바꿀 수 있으므로 검사하지 않고,
 * 항목이 모두 있고 형식이 맞는지(칸, 해금 레벨, 마나, 쿨타임, type 등록, params 키, 문구 키, 효과음/파티클 이름)만 본다.
 */
final class QuasarPlutoniumTestSupport {

    private QuasarPlutoniumTestSupport() {}

    /** yml 을 읽는다. 경고가 하나라도 있으면 실패 */
    static ClubSkillFile load(String club) {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse(club, TestSupport.plugin(SkillConfig.pathFor(club)), SkillConfigTest.capture(warnings));
        assertTrue(warnings.isEmpty(), "경고가 없어야 합니다: " + warnings);
        return f;
    }

    /**
     * 스킬 ID → 그 스킬이 읽는 params 키. yml 에 정확히 이 스킬들만 있고, 각 스킬에 키가 모두 있어야 한다.
     */
    static void checkSkills(ClubSkillFile f, Consumer<SkillRegistry> register, Map<String, Set<String>> expected) {
        SkillRegistry r = new SkillRegistry();
        register.accept(r);
        assertEquals(expected.keySet(), f.skills.keySet(), f.file + " 의 스킬 목록");
        for (SkillDef s : f.skills.values()) {
            String where = f.file + " skills." + s.id;
            assertFalse(s.name == null || s.name.isBlank(), where + " name 이 비어 있습니다");
            assertFalse(s.lore.isEmpty(), where + " lore 가 비어 있습니다");
            assertNotNull(s.material, where + " material");
            assertTrue(s.slot >= 5 && s.slot <= 8, where + " slot 은 5~8 이어야 합니다: " + s.slot);
            assertTrue(s.unlockLevel >= 1, where + " unlock-level");
            assertTrue(s.mana > 0, where + " mana");
            assertTrue(s.cooldown > 0, where + " cooldown");
            assertNotNull(r.activeHandler(s.type), where + " type '" + s.type + "' 이 등록되어 있지 않습니다");
            checkParams(where, s.params, expected.get(s.id));
        }
    }

    /** 패시브 ID → params 키 */
    static void checkPassives(ClubSkillFile f, Consumer<SkillRegistry> register, Map<String, Set<String>> expected) {
        SkillRegistry r = new SkillRegistry();
        register.accept(r);
        assertEquals(expected.keySet(), f.passives.keySet(), f.file + " 의 패시브 목록");
        for (PassiveDef pd : f.passives.values()) {
            String where = f.file + " passives." + pd.id;
            assertFalse(pd.name == null || pd.name.isBlank(), where + " name 이 비어 있습니다");
            assertFalse(pd.lore.isEmpty(), where + " lore 가 비어 있습니다");
            assertTrue(pd.unlockLevel >= 1, where + " unlock-level");
            assertNotNull(r.passiveHandler(pd.type), where + " type '" + pd.type + "' 이 등록되어 있지 않습니다");
            checkParams(where, pd.params, expected.get(pd.id));
        }
    }

    private static void checkParams(String where, SkillParams params, Set<String> keys) {
        for (String key : keys) assertTrue(params.has(key), where + " params." + key + " 가 없습니다");
        for (String key : params.keys()) {
            Object raw = params.getString(key, "");
            if (key.endsWith("sound")) assertConstant(Sound.class, where, key, String.valueOf(raw));
            if (key.endsWith("particle")) assertConstant(Particle.class, where, key, String.valueOf(raw));
        }
    }

    /** 이름이 그 클래스의 상수인지. getField 는 클래스를 초기화하지 않으므로 서버 없이도 된다 */
    private static void assertConstant(Class<?> type, String where, String key, String name) {
        try {
            type.getField(name);
        } catch (NoSuchFieldException e) {
            throw new AssertionError(where + " params." + key + " 의 '" + name + "' 은(는) " + type.getSimpleName() + " 이름이 아닙니다");
        }
    }

    /** 코드가 읽는 params 키가 모두 expected 에 들어 있는지 (yml 에 적지 않은 키를 코드가 읽으면 실패) */
    static void codeReadsOnlyListedParams(String javaFile, Set<String> allKeys) throws IOException {
        String code = source(javaFile);
        Set<String> read = new HashSet<>();
        Matcher m = Pattern.compile("\\.get(?:Double|Int|Ticks|Boolean|String)\\(\"([a-z0-9.\\-]+)\"").matcher(code);
        while (m.find()) read.add(m.group(1));
        Matcher c = Pattern.compile("\\.getConstant\\([A-Za-z]+\\.class, \"([a-z0-9.\\-]+)\"").matcher(code);
        while (c.find()) read.add(c.group(1));
        assertFalse(read.isEmpty(), javaFile + " 에서 params 읽기를 찾지 못했습니다");
        read.removeAll(allKeys);
        assertTrue(read.isEmpty(), javaFile + " 가 읽지만 테스트 목록(yml)에 없는 params 키: " + read);
    }

    /** 코드가 보내는 동아리 문구 키가 모두 yml messages 에 있는지 */
    static void codeMessagesExist(String javaFile, ClubSkillFile f) throws IOException {
        String code = source(javaFile);
        Matcher m = Pattern.compile("(?:send|message|actionBar)\\((?:[a-zA-Z]+, )?(?:[a-z]+ \\? )?\"([a-z0-9\\-]+)\"(?: : \"([a-z0-9\\-]+)\")?")
                .matcher(code);
        int found = 0;
        while (m.find()) {
            for (int g = 1; g <= 2; g++) {
                if (m.group(g) == null) continue;
                found++;
                assertTrue(f.hasMessage(m.group(g)), f.file + " messages." + m.group(g) + " 가 없습니다");
            }
        }
        assertTrue(found > 0, javaFile + " 에서 문구 키를 찾지 못했습니다");
    }

    private static String source(String javaFile) throws IOException {
        return Files.readString(Path.of("src", "main", "java", "kr", "ishs", "raibit", "ishsMinecraftRpg", "skill", "club", javaFile),
                StandardCharsets.UTF_8);
    }
}
