package kr.ishs.raibit.ishsMinecraftRpg.npc;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.EntityType;
import org.bukkit.configuration.file.FileConfiguration;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * npcs.yml 에서 읽은 NPC 목록. 서버(Citizens) 없이도 읽고 검증할 수 있다.
 * 실제 NPC 생성은 {@link NpcManager} 가 한다.
 */
public final class NpcConfig {

    private NpcConfig() {}

    /** NPC 키: 영어 소문자/숫자/밑줄. BetonQuest 의 NPC 이름으로도 쓰이므로 이 형식만 허용한다. */
    public static final Pattern KEY_PATTERN = Pattern.compile("[a-z][a-z0-9_]*");

    public static final class Npc {
        public final String key;
        public final String name;
        public final String place;
        public final EntityType type;      // NPC 형태 (기본 PLAYER, 예: CAT)
        public final String skin;          // 비어 있으면 스킨 지정 없음 (PLAYER 형태에만 적용)
        public final String skinTexture;   // 직접 만든 스킨의 Mojang 서명 텍스처 값(base64). 비어 있으면 skin 닉네임을 쓴다
        public final String skinSignature; // skinTexture 의 서명(base64). skinTexture 와 항상 함께 있다
        public final String variant;       // 형태별 세부 종류 (CAT 의 무늬 등). 비어 있으면 지정 없음
        public final boolean sitting;      // 앉아 있는 자세 (CAT 등)
        public final boolean sneaking;     // 웅크린 자세 (PLAYER). 크기는 그대로, 키만 낮아진다
        public final boolean viceModel;    // 교감선생님 전용 작고 넓은 모형. 켜지면 웅크림 대신 쓴다
        public final String world;         // 비어 있으면 기본 월드
        public final double x, y, z;
        public final float yaw, pitch;
        public final boolean lookAtPlayer;
        public final String conversation;  // BetonQuest 대화 이름 (conversations/<이름>.yml)

        Npc(String key, String name, String place, EntityType type, String skin, String skinTexture, String skinSignature,
            String variant, boolean sitting, boolean sneaking, boolean viceModel, String world,
            double x, double y, double z, float yaw, float pitch, boolean lookAtPlayer, String conversation) {
            this.key = key;
            this.name = name;
            this.place = place;
            this.type = type;
            this.skin = skin;
            this.skinTexture = skinTexture;
            this.skinSignature = skinSignature;
            this.variant = variant;
            this.sitting = sitting;
            this.sneaking = sneaking;
            this.viceModel = viceModel;
            this.world = world;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.lookAtPlayer = lookAtPlayer;
            this.conversation = conversation;
        }

        /** skin-texture 와 skin-signature 가 둘 다 올바르게 적혀 있으면 true (닉네임 skin 보다 우선한다) */
        public boolean hasCustomSkin() {
            return !skinTexture.isEmpty();
        }
    }

    private static Map<String, Npc> npcs = Collections.emptyMap();

    public static void load(FileConfiguration cfg, Logger log) {
        npcs = parse(cfg, log);
    }

    public static Map<String, Npc> all() {
        return npcs;
    }

    /** 테스트와 로드에서 함께 쓴다. 잘못된 항목은 경고하고 건너뛴다. */
    public static Map<String, Npc> parse(FileConfiguration cfg, Logger log) {
        Map<String, Npc> out = new LinkedHashMap<>();
        ConfigurationSection root = cfg.getConfigurationSection("npcs");
        if (root == null) return out;

        double ox = cfg.getDouble("offset.x", 0), oy = cfg.getDouble("offset.y", 0), oz = cfg.getDouble("offset.z", 0);

        for (String key : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(key);
            if (s == null) continue;
            if (!KEY_PATTERN.matcher(key).matches()) {
                warn(log, key, "NPC 키는 영어 소문자/숫자/밑줄만 쓸 수 있습니다. (예: vice_principal)");
                continue;
            }
            if (!s.isConfigurationSection("location")
                    || !s.isSet("location.x") || !s.isSet("location.y") || !s.isSet("location.z")) {
                warn(log, key, "location 의 x, y, z 가 필요합니다.");
                continue;
            }
            String[] custom = parseCustomSkin(s, key, log);
            EntityType type = parseType(s.getString("type", "PLAYER"), key, log);
            String model = s.getString("model", "");
            boolean viceModel = model.equals("vice_principal") && type == EntityType.PLAYER && !custom[0].isEmpty();
            if (!model.isEmpty() && !viceModel && log != null) {
                log.warning("[npcs.yml] '" + key + "' 의 model을 쓸 수 없어 기본 체형으로 표시합니다. (vice_principal, PLAYER, 직접 그린 스킨 필요)");
            }
            out.put(key, new Npc(
                    key,
                    s.getString("name", key),
                    java.util.Objects.requireNonNullElse(s.getString("place"), ""),
                    type,
                    s.getString("skin", ""),
                    custom[0],
                    custom[1],
                    s.getString("variant", ""),
                    s.getBoolean("sitting", false),
                    !viceModel && s.getBoolean("sneaking", false),
                    viceModel,
                    s.getString("world", ""),
                    s.getDouble("location.x") + ox,
                    s.getDouble("location.y") + oy,
                    s.getDouble("location.z") + oz,
                    (float) s.getDouble("location.yaw", 0),
                    (float) s.getDouble("location.pitch", 0),
                    s.getBoolean("look-at-player", true),
                    s.getString("conversation", key)));
        }
        return out;
    }

    /**
     * BetonQuest 에 알려 줄 NPC 연결 파일 내용. NPC 키별로 실제 Citizens ID 를 연결한다.
     * (BetonQuest 는 패키지 폴더의 모든 yml 을 합쳐 읽으므로 main.yml 을 건드리지 않아도 된다)
     */
    public static String betonQuestBindings(Map<String, Integer> citizensIds, Map<String, Npc> defs) {
        List<String> keys = new ArrayList<>(citizensIds.keySet());
        Collections.sort(keys);
        StringBuilder sb = new StringBuilder();
        sb.append("# 자동 생성 파일입니다. 직접 수정하지 마세요. (npcs.yml 을 고치면 서버가 다시 만듭니다)\n");
        sb.append("npcs:\n");
        for (String k : keys) sb.append("  ").append(k).append(": \"citizens ").append(citizensIds.get(k)).append("\"\n");
        sb.append("npc_conversations:\n");
        for (String k : keys) sb.append("  ").append(k).append(": ").append(defs.get(k).conversation).append("\n");
        return sb.toString();
    }

    /**
     * 직접 만든 스킨(skin-texture, skin-signature). 둘 중 하나만 있거나 형식이 틀리면 경고하고 무시한다.
     * (NPC 는 그대로 만들고, skin 닉네임이 있으면 그것을 쓴다)
     *
     * @return {텍스처, 서명}. 쓰지 않으면 둘 다 빈 문자열
     */
    private static String[] parseCustomSkin(ConfigurationSection s, String key, Logger log) {
        String texture = compact(s.getString("skin-texture", ""));
        String signature = compact(s.getString("skin-signature", ""));
        if (texture.isEmpty() && signature.isEmpty()) return new String[] {"", ""};
        String problem = checkCustomSkin(texture, signature);
        if (problem != null) {
            if (log != null) log.warning("[npcs.yml] '" + key + "' 의 직접 만든 스킨을 쓰지 않습니다. " + problem);
            return new String[] {"", ""};
        }
        return new String[] {texture, signature};
    }

    /**
     * skin-texture / skin-signature 쌍이 Citizens 에 넣을 수 있는 모양인지 확인한다. (서명이 진짜인지는 게임이 확인한다)
     *
     * @return 문제가 없으면 null, 있으면 기획팀이 읽을 설명
     */
    public static String checkCustomSkin(String texture, String signature) {
        if (texture.isEmpty()) return "skin-signature 만 있고 skin-texture 가 없습니다. (둘 다 적어야 합니다)";
        if (signature.isEmpty()) return "skin-texture 만 있고 skin-signature 가 없습니다. (둘 다 적어야 합니다)";
        byte[] value = decode(texture);
        if (value == null) return "skin-texture 가 base64 글자가 아닙니다. (MineSkin 의 value 를 그대로 붙여 넣으세요)";
        String json = new String(value, StandardCharsets.UTF_8);
        if (!json.contains("\"textures\"") || !json.contains("\"SKIN\"")) {
            return "skin-texture 안에 스킨 주소(textures.SKIN)가 없습니다. (MineSkin 의 value 를 그대로 붙여 넣으세요)";
        }
        byte[] sig = decode(signature);
        if (sig == null) return "skin-signature 가 base64 글자가 아닙니다. (MineSkin 의 signature 를 그대로 붙여 넣으세요)";
        if (sig.length < 256) return "skin-signature 가 너무 짧습니다. 중간이 잘리지 않았는지 확인하세요.";
        return null;
    }

    private static byte[] decode(String base64) {
        try {
            return Base64.getDecoder().decode(base64);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 긴 값을 여러 줄로 적어도 되도록 공백과 줄바꿈을 지운다. */
    private static String compact(String raw) {
        return raw == null ? "" : raw.replaceAll("\\s+", "");
    }

    /** 형태 이름(EntityType). 알 수 없거나 NPC 로 쓸 수 없으면 경고하고 PLAYER. */
    private static EntityType parseType(String raw, String key, Logger log) {
        try {
            EntityType type = EntityType.valueOf(raw.trim().toUpperCase(Locale.ROOT));
            if (type.isAlive() || type == EntityType.PLAYER) return type;
        } catch (IllegalArgumentException ignored) {
            // 아래에서 경고
        }
        if (log != null) log.warning("[npcs.yml] '" + key + "' 의 type '" + raw + "' 를 쓸 수 없어 PLAYER 로 만듭니다. (예: PLAYER, CAT)");
        return EntityType.PLAYER;
    }

    private static void warn(Logger log, String key, String why) {
        if (log != null) log.warning("[npcs.yml] '" + key + "' 를 건너뜁니다. " + why);
    }
}
