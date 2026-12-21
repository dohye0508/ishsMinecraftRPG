package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class SkillConfigTest {

    /** 경고를 out 에 모으는 Logger (동아리 테스트에서도 쓴다) */
    public static Logger capture(List<String> out) {
        Logger log = Logger.getLogger("test-skills-" + System.nanoTime());
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override public void publish(LogRecord record) { out.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        return log;
    }

    /** 여러 줄 글을 YAML 로 */
    public static YamlConfiguration yaml(String... lines) {
        YamlConfiguration y = new YamlConfiguration();
        try {
            y.loadFromString(String.join("\n", lines));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
        return y;
    }

    private static final String[] SAMPLE = {
            "skills:",
            "  proof:",
            "    name: \"&b증명\"",
            "    lore: [\"&7한 줄\", \"&7두 줄\"]",
            "    material: BOOK",
            "    slot: 4",
            "    tier: signature",
            "    mana: 25",
            "    cooldown: 2.5",
            "    damage-cap: 40",
            "    hit-effects:",
            "      - {effect: slowness, seconds: 3, level: 2}",
            "      - {effect: GLOWING, seconds: 1.5}",
            "    type: logic_proof",
            "    params:",
            "      damage: 12",
            "      range: 20",
            "  basic:",
            "    name: 기본",
            "    material: PAPER",
            "    slot: 4",
            "    type: fireball",
            "passives:",
            "  sharp:",
            "    name: 날카로움",
            "    type: logic_sharp",
            "    params: { multiplier: 0.8 }",
            "messages:",
            "  hit: \"&a{target} 적중!\"",
            "  lines: [\"a {n}\", \"b\"]",
    };

    @Test
    void parsesSkillsPassivesAndMessages() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("logic", yaml(SAMPLE), capture(warnings));
        assertTrue(warnings.isEmpty(), "경고가 없어야 합니다: " + warnings);

        assertEquals("LOGIC", f.club);
        assertEquals("logic.yml", f.file);
        assertEquals(List.of("proof", "basic"), new ArrayList<>(f.skills.keySet()), "파일 순서 유지");

        SkillDef proof = f.skills.get("proof");
        assertEquals("LOGIC:proof", proof.key());
        assertEquals("&b증명", proof.name);
        assertEquals(List.of("&7한 줄", "&7두 줄"), proof.lore);
        assertEquals(Material.BOOK, proof.material);
        assertEquals(4, proof.slot);
        assertEquals(SkillTier.SIGNATURE, proof.tier);
        assertEquals(40.0, proof.damageCap);
        assertEquals(List.of(new HitEffect("SLOWNESS", 3, 2), new HitEffect("GLOWING", 1.5, 1)), proof.hitEffects);
        assertFalse(f.staffKit);
        assertEquals(25.0, proof.mana);
        assertEquals(2.5, proof.cooldown);
        assertEquals("logic_proof", proof.type);
        assertEquals(12.0, proof.params.getDouble("damage", 0));
        assertEquals(20, proof.params.getInt("range", 0));

        SkillDef basic = f.skills.get("basic");
        assertNull(basic.tier, "tier 가 없으면 언제나 쓸 수 있음");
        assertEquals(0.0, basic.damageCap, "damage-cap 이 없으면 직접 피해 없음");
        assertTrue(basic.hitEffects.isEmpty());
        assertEquals(0.0, basic.mana);
        assertEquals(0.0, basic.cooldown);

        PassiveDef sharp = f.passives.get("sharp");
        assertNotNull(sharp);
        assertEquals(0.8, sharp.params.getDouble("multiplier", 1.0));

        assertEquals("§a철수 적중!", f.message("hit", "target", "철수"));
        assertEquals(List.of("a 1", "b"), f.messageLines("lines", "n", 1));
    }

    @Test
    void invalidSkillsAreSkippedWithFileTaggedWarnings() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("WIN", yaml(
                "skills:",
                "  no_type: { name: a, material: BOOK, slot: 4 }",
                "  bad_material: { name: a, material: NOPE, slot: 4, type: x }",
                "  low_slot: { name: a, material: BOOK, slot: 3, type: x }",
                "  high_slot: { name: a, material: BOOK, slot: 9, type: x }",
                "  fixed: { name: a, material: BOOK, slot: 8, type: x, unlock-level: 0, mana: -5, cooldown: -1 }",
                "passives:",
                "  no_type: { name: p }"), capture(warnings));

        assertEquals(List.of("fixed"), new ArrayList<>(f.skills.keySet()));
        SkillDef fixed = f.skills.get("fixed");
        assertNull(fixed.tier);
        assertEquals(0.0, fixed.mana);
        assertEquals(0.0, fixed.cooldown);
        assertTrue(f.passives.isEmpty());
        // 건너뛴 4개 + 고친 값 3개 + 패시브 1개
        assertEquals(8, warnings.size(), "경고: " + warnings);
        assertTrue(warnings.stream().allMatch(w -> w.startsWith("[skills/win.yml] ")), "경고는 파일 이름으로 시작: " + warnings);
    }

    @Test
    void badTierHitEffectsAndOldUnlockLevelWarn() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("QUASAR", yaml(
                "staff-kit: true",
                "skills:",
                "  a: { name: a, material: BOOK, slot: 6, type: x, tier: legendary, damage-cap: -3,",
                "       hit-effects: [{effect: POISON}, {seconds: 2}, {effect: WITHER, seconds: 2, level: 0}, {effect: WITHER, seconds: 2}] }",
                "passives:",
                "  p: { name: p, type: y, unlock-level: 5 }"), capture(warnings));
        SkillDef a = f.skills.get("a");
        assertNull(a.tier, "모르는 tier");
        assertEquals(0.0, a.damageCap);
        assertEquals(List.of(new HitEffect("WITHER", 2, 1)), a.hitEffects, "형식이 맞는 효과만");
        assertTrue(f.staffKit);
        // tier 1, damage-cap 1, hit-effects 3, 패시브 unlock-level 1
        assertEquals(6, warnings.size(), "경고: " + warnings);
    }

    @Test
    void missingSkillsSectionWarnsButEmptySectionDoesNot() {
        List<String> warnings = new ArrayList<>();
        SkillConfig.parse("TNT", yaml("messages: {}"), capture(warnings));
        assertEquals(1, warnings.size());

        warnings.clear();
        ClubSkillFile f = SkillConfig.parse("TNT", yaml("skills: {}", "passives: {}", "messages: {}"), capture(warnings));
        assertTrue(warnings.isEmpty(), "" + warnings);
        assertTrue(f.skills.isEmpty());
    }

    @Test
    void missingClubMessageReturnsKeyAndWarnsOnce() {
        List<String> warnings = new ArrayList<>();
        ClubSkillFile f = SkillConfig.parse("QUASAR", yaml("skills: {}"), capture(warnings));
        assertEquals("nope", f.message("nope"));
        assertEquals("nope", f.message("nope"));
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("[skills/quasar.yml] messages.nope"));
    }

    @Test
    void lookupByKeyAfterSet() {
        ClubSkillFile f = SkillConfig.parse("LOGIC", yaml(SAMPLE), null);
        SkillConfig.set(List.of(f));
        assertEquals(f.skills.get("proof"), SkillConfig.skill("LOGIC:proof"));
        assertEquals(f.skills.get("basic"), SkillConfig.skill("logic", "basic"));
        assertNull(SkillConfig.skill("LOGIC:nope"));
        assertNull(SkillConfig.skill("bogus"));
        assertNull(SkillConfig.skill(null));
        assertEquals(2, SkillConfig.skillCount());
        SkillConfig.set(List.of());
    }

    @Test
    void pathsUseLowercaseClubId() {
        assertEquals("plutonium.yml", SkillConfig.fileNameFor("PLUTONIUM"));
        assertEquals("skills/raibit.yml", SkillConfig.pathFor("RAIBIT"));
    }

    @Test
    void bundledClubFilesLoadWithoutWarnings() {
        for (String club : TestSupport.plugin("clubs.yml").getConfigurationSection("clubs").getKeys(false)) {
            List<String> warnings = new ArrayList<>();
            ClubSkillFile f = SkillConfig.parse(club, TestSupport.plugin(SkillConfig.pathFor(club)), capture(warnings));
            assertTrue(warnings.isEmpty(), SkillConfig.pathFor(club) + " 경고: " + warnings);
            for (SkillDef s : f.skills.values()) {
                assertTrue(s.slot >= SkillConfig.MIN_SLOT && s.slot <= SkillConfig.MAX_SLOT, s.key());
            }
        }
    }
}
