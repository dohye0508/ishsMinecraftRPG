package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.Material;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillParamsTest {

    private final List<String> warnings = new ArrayList<>();
    private SkillParams params;

    @BeforeEach
    void setUp() {
        SkillParams.resetWarnings();
        Logger log = SkillConfigTest.capture(warnings);
        ClubSkillFile f = SkillConfig.parse("LOGIC", SkillConfigTest.yaml(
                "skills:",
                "  s:",
                "    material: BOOK",
                "    name: s",
                "    slot: 5",
                "    type: t",
                "    params:",
                "      damage: 12.5",
                "      count: \"3\"",
                "      word: abc",
                "      flag: true",
                "      seconds: 1.5",
                "      item: book",
                "      bad-item: NOT_AN_ITEM",
                "      names: [a, b]",
                "      stage:",
                "        power: 2"), log);
        params = f.skills.get("s").params;
        warnings.clear();
    }

    @Test
    void readsValuesOfEachType() {
        assertEquals(12.5, params.getDouble("damage", 0));
        assertEquals(13, params.getInt("damage", 0), "반올림");
        assertEquals(3, params.getInt("count", 0), "글자로 적은 숫자");
        assertTrue(params.getBoolean("flag", false));
        assertEquals("abc", params.getString("word", ""));
        assertEquals(30, params.getTicks("seconds", 0));
        assertEquals(List.of("a", "b"), params.getStringList("names"));
        assertEquals(2.0, params.sub("stage").getDouble("power", 0));
        assertEquals(2.0, params.getDouble("stage.power", 0), "점으로 하위 항목");
        assertEquals(Material.BOOK, params.getConstant(Material.class, "item", "STONE"), "소문자도 찾음 (Sound, Particle 도 같은 방식)");
        assertTrue(warnings.isEmpty(), "" + warnings);
    }

    @Test
    void missingOrWrongValuesUseDefaultAndWarnOnceWithLocation() {
        assertEquals(7.0, params.getDouble("missing", 7.0));
        assertEquals(7.0, params.getDouble("missing", 7.0));
        assertEquals(1, warnings.size(), "같은 키는 한 번만 경고");
        assertEquals("[skills/logic.yml] skills.s.params.missing 값이 없어 기본값 7.0 을(를) 씁니다.", warnings.get(0));

        assertEquals(4, params.getInt("word", 4));
        assertFalse(params.getBoolean("word", false));
        assertEquals(Material.STONE, params.getConstant(Material.class, "bad-item", "STONE"));
        assertEquals(1.0, params.sub("stage").getDouble("nope", 1.0));
        assertEquals(4, warnings.size(), "키마다 한 번 (word 는 두 번 읽어도 한 번): " + warnings);
        assertTrue(warnings.get(3).startsWith("[skills/logic.yml] skills.s.params.stage.nope"), warnings.get(3));
    }

    @Test
    void emptyParamsAlwaysUseDefaults() {
        SkillParams empty = SkillParams.empty("[x]", null);
        assertEquals(3.0, empty.getDouble("a", 3.0));
        assertFalse(empty.has("a"));
        assertTrue(empty.keys().isEmpty());
    }
}
