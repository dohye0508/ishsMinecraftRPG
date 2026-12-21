package kr.ishs.raibit.ishsMinecraftRpg.npc;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NpcConfigTest {

    private static YamlConfiguration yaml(String text) {
        try {
            YamlConfiguration c = new YamlConfiguration();
            c.loadFromString(text);
            return c;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void parsesFieldsAndDefaults() {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                npcs:
                  teacher:
                    name: "&6선생님"
                    skin: Notch
                    location: {x: 1.5, y: -61, z: 2, yaw: 90}
                """), null);
        NpcConfig.Npc t = npcs.get("teacher");
        assertEquals("&6선생님", t.name);
        assertEquals("Notch", t.skin);
        assertEquals(1.5, t.x);
        assertEquals(90f, t.yaw);
        assertTrue(t.lookAtPlayer, "look-at-player 기본값은 true");
        assertEquals("teacher", t.conversation, "conversation 기본값은 NPC 키");
        assertEquals("", t.world);
    }

    @Test
    void offsetMovesEveryNpc() {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                offset: {x: 10, y: 0, z: -5}
                npcs:
                  a:
                    location: {x: 1, y: 2, z: 3}
                """), null);
        assertEquals(11, npcs.get("a").x);
        assertEquals(2, npcs.get("a").y);
        assertEquals(-2, npcs.get("a").z);
    }

    @Test
    void invalidEntriesAreSkipped() {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                npcs:
                  BadKey:
                    location: {x: 1, y: 2, z: 3}
                  no_location:
                    name: "x"
                  ok:
                    location: {x: 1, y: 2, z: 3}
                """), null);
        assertEquals(java.util.Set.of("ok"), npcs.keySet());
    }

    @Test
    void betonQuestBindingsLinkKeyToCitizensIdAndConversation() {
        Map<String, NpcConfig.Npc> defs = NpcConfig.parse(yaml("""
                npcs:
                  principal:
                    location: {x: 1, y: 2, z: 3}
                    conversation: principal_talk
                """), null);
        Map<String, Integer> ids = new LinkedHashMap<>();
        ids.put("principal", 7);
        String out = NpcConfig.betonQuestBindings(ids, defs);

        YamlConfiguration parsed = yaml(out);
        assertEquals("citizens 7", parsed.getString("npcs.principal"));
        assertEquals("principal_talk", parsed.getString("npc_conversations.principal"));
        assertFalse(out.isBlank());
    }

    @Test
    void typeDefaultsToPlayerAndAcceptsAnimals() {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                npcs:
                  person:
                    location: {x: 1, y: 2, z: 3}
                  cat:
                    type: cat
                    variant: SIAMESE
                    sitting: true
                    location: {x: 1, y: 2, z: 3}
                """), null);
        assertEquals(org.bukkit.entity.EntityType.PLAYER, npcs.get("person").type);
        assertEquals(org.bukkit.entity.EntityType.CAT, npcs.get("cat").type);
        assertEquals("SIAMESE", npcs.get("cat").variant);
        assertTrue(npcs.get("cat").sitting);
        assertFalse(npcs.get("person").sitting);
        assertFalse(npcs.get("person").sneaking, "sneaking 기본값은 false");
    }

    @Test
    void unusableTypeFallsBackToPlayer() {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                npcs:
                  typo:
                    type: CATT
                    location: {x: 1, y: 2, z: 3}
                  arrow:
                    type: ARROW
                    location: {x: 1, y: 2, z: 3}
                """), null);
        assertEquals(org.bukkit.entity.EntityType.PLAYER, npcs.get("typo").type);
        assertEquals(org.bukkit.entity.EntityType.PLAYER, npcs.get("arrow").type, "살아 있는 생물이 아니면 쓸 수 없다");
    }

    @Test
    void sneakingIsRead() {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                npcs:
                  short_teacher:
                    sneaking: true
                    location: {x: 1, y: 2, z: 3}
                """), null);
        assertTrue(npcs.get("short_teacher").sneaking);
    }


    @Test
    void viceModelNeedsPlayerAndCustomSkin() {
        List<String> warnings = new ArrayList<>();
        NpcConfig.Npc t = teacher("""
                    skin-texture: "%s"
                    skin-signature: "%s"
                    sneaking: true
                    model: vice_principal
                """.formatted(TEXTURE, SIGNATURE), warnings);
        assertTrue(t.viceModel);
        assertFalse(t.sneaking, "전용 체형은 웅크림 대신 쓴다");
        assertTrue(warnings.isEmpty(), warnings.toString());

        warnings.clear();
        NpcConfig.Npc missingPair = teacher("    model: vice_principal\n", warnings);
        assertFalse(missingPair.viceModel);
        assertFalse(warnings.isEmpty(), "직접 그린 스킨이 없으면 model 경고가 있어야 한다");

        warnings.clear();
        NpcConfig.Npc wrongModel = teacher("""
                    skin-texture: "%s"
                    skin-signature: "%s"
                    model: other_model
                """.formatted(TEXTURE, SIGNATURE), warnings);
        assertFalse(wrongModel.viceModel);
        assertFalse(warnings.isEmpty());

        warnings.clear();
        NpcConfig.Npc cat = teacher("""
                    type: cat
                    skin-texture: "%s"
                    skin-signature: "%s"
                    model: vice_principal
                """.formatted(TEXTURE, SIGNATURE), warnings);
        assertFalse(cat.viceModel);
        assertFalse(warnings.isEmpty());

        warnings.clear();
        NpcConfig.Npc ordinary = teacher("", warnings);
        assertFalse(ordinary.viceModel);
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    // ---- 직접 만든 스킨 (skin-texture / skin-signature)

    /** MineSkin 이 돌려주는 value 와 같은 모양(base64 JSON)의 가짜 텍스처 */
    private static final String TEXTURE = Base64.getEncoder().encodeToString(
            "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/abc\"}}}"
                    .getBytes(StandardCharsets.UTF_8));
    /** Mojang 서명과 같은 길이(512바이트)의 가짜 서명 */
    private static final String SIGNATURE = Base64.getEncoder().encodeToString(new byte[512]);

    /** 경고를 모으는 로거 */
    private static Logger capture(List<String> warnings) {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { warnings.add(r.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        return log;
    }

    private static NpcConfig.Npc teacher(String skinLines, List<String> warnings) {
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(yaml("""
                npcs:
                  teacher:
                    skin: Notch
                %s
                    location: {x: 1, y: 2, z: 3}
                """.formatted(skinLines)), capture(warnings));
        NpcConfig.Npc t = npcs.get("teacher");
        assertNotNull(t, "스킨 값이 틀려도 NPC 자체는 만들어야 한다");
        return t;
    }

    @Test
    void customSkinPairIsRead() {
        List<String> warnings = new ArrayList<>();
        NpcConfig.Npc t = teacher("""
                    skin-texture: "%s"
                    skin-signature: "%s"
                """.formatted(TEXTURE, SIGNATURE), warnings);
        assertTrue(t.hasCustomSkin());
        assertEquals(TEXTURE, t.skinTexture);
        assertEquals(SIGNATURE, t.skinSignature);
        assertEquals("Notch", t.skin, "닉네임 skin 은 그대로 남는다 (직접 만든 스킨이 우선)");
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void customSkinMayBeSplitOverLines() {
        // 긴 값을 여러 줄로 적어도(YAML 접기) 공백을 지워서 읽는다
        String half = TEXTURE.substring(0, TEXTURE.length() / 2);
        String rest = TEXTURE.substring(TEXTURE.length() / 2);
        NpcConfig.Npc t = teacher("""
                    skin-texture: >-
                      %s
                      %s
                    skin-signature: "%s"
                """.formatted(half, rest, SIGNATURE), new ArrayList<>());
        assertTrue(t.hasCustomSkin());
        assertEquals(TEXTURE, t.skinTexture);
    }

    @Test
    void noCustomSkinByDefault() {
        List<String> warnings = new ArrayList<>();
        NpcConfig.Npc t = teacher("", warnings);
        assertFalse(t.hasCustomSkin());
        assertEquals("", t.skinTexture);
        assertEquals("", t.skinSignature);
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    void halfOfThePairIsIgnoredWithWarning() {
        List<String> warnings = new ArrayList<>();
        NpcConfig.Npc onlyTexture = teacher("    skin-texture: \"%s\"\n".formatted(TEXTURE), warnings);
        assertFalse(onlyTexture.hasCustomSkin());
        assertEquals("Notch", onlyTexture.skin, "직접 만든 스킨을 못 쓰면 닉네임 스킨으로 돌아간다");
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("skin-signature"), warnings.get(0));

        warnings.clear();
        NpcConfig.Npc onlySignature = teacher("    skin-signature: \"%s\"\n".formatted(SIGNATURE), warnings);
        assertFalse(onlySignature.hasCustomSkin());
        assertEquals(1, warnings.size());
        assertTrue(warnings.get(0).contains("skin-texture"), warnings.get(0));
    }

    @Test
    void malformedCustomSkinIsRejected() {
        assertNull(NpcConfig.checkCustomSkin(TEXTURE, SIGNATURE));
        assertNotNull(NpcConfig.checkCustomSkin("이건 base64 가 아님", SIGNATURE), "base64 가 아닌 텍스처");
        String notSkin = Base64.getEncoder().encodeToString("{\"hello\":1}".getBytes(StandardCharsets.UTF_8));
        assertNotNull(NpcConfig.checkCustomSkin(notSkin, SIGNATURE), "textures.SKIN 이 없는 텍스처");
        assertNotNull(NpcConfig.checkCustomSkin(TEXTURE, "%%%"), "base64 가 아닌 서명");
        assertNotNull(NpcConfig.checkCustomSkin(TEXTURE, SIGNATURE.substring(0, 100)), "중간이 잘린 서명");
        assertNotNull(NpcConfig.checkCustomSkin("", SIGNATURE));
        assertNotNull(NpcConfig.checkCustomSkin(TEXTURE, ""));

        List<String> warnings = new ArrayList<>();
        NpcConfig.Npc t = teacher("""
                    skin-texture: "%s"
                    skin-signature: "%s"
                """.formatted(notSkin, SIGNATURE), warnings);
        assertFalse(t.hasCustomSkin());
        assertEquals(1, warnings.size());
    }

    @Test
    void customSkinsInNpcsYmlAreUsable() {
        // 실제 npcs.yml 에 적힌 직접 만든 스킨은 모두 형식이 맞아야 한다 (틀리면 경고 후 닉네임 스킨으로 나온다)
        YamlConfiguration cfg = TestSupport.plugin("npcs.yml");
        List<String> warnings = new ArrayList<>();
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(cfg, capture(warnings));
        ConfigurationSection raw = cfg.getConfigurationSection("npcs");
        int custom = 0;
        for (String key : raw.getKeys(false)) {
            if (!raw.isSet(key + ".skin-texture") && !raw.isSet(key + ".skin-signature")) continue;
            custom++;
            String problem = NpcConfig.checkCustomSkin(
                    raw.getString(key + ".skin-texture", "").replaceAll("\\s+", ""),
                    raw.getString(key + ".skin-signature", "").replaceAll("\\s+", ""));
            assertNull(problem, key + ": " + problem);
            assertTrue(npcs.get(key).hasCustomSkin(), key);
        }
        assertTrue(custom > 0, "직접 만든 스킨 예시(교장/교감선생님)가 있어야 한다");
        assertTrue(warnings.stream().noneMatch(w -> w.contains("스킨")), warnings.toString());
        assertTrue(npcs.get("vice_principal").viceModel, "실제 npcs.yml 의 교감선생님은 전용 체형");
        assertFalse(npcs.get("principal").viceModel, "교장선생님은 기본 체형");
    }

    @Test
    void viceModelResourceHasExpectedCompactGeometry() {
        NpcConfig.Npc def = teacher("""
                    skin-texture: "%s"
                    skin-signature: "%s"
                """.formatted(TEXTURE, SIGNATURE), new ArrayList<>());
        List<ViceModel.Part> parts = ViceModel.parts(def);

        assertEquals(6, parts.size());
        ViceModel.Part head = parts.stream().filter(p -> p.name().equals("head")).findFirst().orElseThrow();
        assertEquals(TEXTURE, head.texture());
        assertEquals(SIGNATURE, head.signature());
        assertTrue(head.width() >= 8);
        assertEquals(4, parts.stream().map(ViceModel.Part::texture).distinct().count(), "머리/몸/팔/다리 스킨이 각각 달라야 한다");

        List<ViceModel.Part> arms = parts.stream().filter(p -> p.name().equals("arm")).toList();
        List<ViceModel.Part> legs = parts.stream().filter(p -> p.name().equals("leg")).toList();
        assertEquals(2, arms.size());
        assertEquals(2, legs.size());
        assertEquals(0, arms.get(0).x() + arms.get(1).x(), 0.0001, "팔은 좌우 대칭");
        assertEquals(0, legs.get(0).x() + legs.get(1).x(), 0.0001, "다리는 좌우 대칭");

        for (ViceModel.Part leg : legs) {
            assertEquals(0, leg.y() - leg.height() / 2, 0.001, "다리 아래쪽은 땅에 닿아야 한다");
        }
        for (ViceModel.Part part : parts) {
            assertTrue(part.y() + part.height() / 2 < 32, part.name() + " 의 꼭대기는 플레이어 키보다 낮아야 한다");
        }

        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        for (ViceModel.Part arm : arms) {
            minX = Math.min(minX, arm.x() - arm.width() / 2);
            maxX = Math.max(maxX, arm.x() + arm.width() / 2);
        }
        assertTrue(maxX - minX > 16, "팔을 포함한 전체 폭은 기본 플레이어보다 넓어야 한다");

        ViceModel.Part body = parts.stream().filter(p -> p.name().equals("body")).findFirst().orElseThrow();
        assertTrue(body.depth() > 4, "몸통은 기본 플레이어보다 두꺼워야 한다");
    }
}
