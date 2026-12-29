package kr.ishs.raibit.ishsMinecraftRpg.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;

import org.bukkit.Material;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Turns item textures into the three files players need: a Java resource pack, a Bedrock resource pack
 * and the Geyser mapping that tells Bedrock which picture belongs to which Java item.
 *
 * <p>Java finds a texture through the item's {@code minecraft:item_model} component
 * ({@code ishsrpg:<item id>}), which {@link CustomItems} sets on new items. Geyser matches the same
 * component. The output is byte-for-byte stable for the same input, so restarts don't make players
 * download the pack again.
 */
public final class ItemPackBuilder {
    /** Resource pack format of Java Edition 1.21.11. */
    static final int JAVA_PACK_FORMAT = 75;

    static final String NS = CustomItems.MODEL_NAMESPACE;
    static final UUID BEDROCK_HEADER = UUID.nameUUIDFromBytes("ishsrpg:bedrock-pack".getBytes(StandardCharsets.UTF_8));
    static final UUID BEDROCK_MODULE =
            UUID.nameUUIDFromBytes("ishsrpg:bedrock-pack-resources".getBytes(StandardCharsets.UTF_8));

    private static final LocalDateTime ZIP_TIME = LocalDateTime.of(2026, 1, 1, 0, 0);
    private static final Pattern ID = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern COLOR = Pattern.compile("(?i)[§&][0-9a-fk-orx]");
    private static final byte[] PNG_SIGNATURE = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n'};
    private static final Gson JSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    /** One item picture. {@code name} may contain color codes. */
    public record Texture(String id, Material material, String name, boolean handheld, byte[] png) {}

    /** The built packs. {@code ids} are the items that got a picture. */
    public record Packs(byte[] javaZip, byte[] javaSha1, byte[] bedrockPack, byte[] geyserMappings, Set<String> ids) {
        public boolean isEmpty() {
            return ids.isEmpty();
        }
    }

    private ItemPackBuilder() {}

    /** Whether an item ID can be used as a texture and model name. */
    public static boolean validId(String id) {
        return id != null && ID.matcher(id).matches();
    }

    /** Width and height of a PNG, or null when the bytes are not a PNG. */
    public static int[] pngSize(byte[] png) {
        if (png == null || png.length < 24) return null;
        for (int i = 0; i < PNG_SIGNATURE.length; i++) if (png[i] != PNG_SIGNATURE[i]) return null;
        if (png[12] != 'I' || png[13] != 'H' || png[14] != 'D' || png[15] != 'R') return null;
        return new int[] {readInt(png, 16), readInt(png, 20)};
    }

    /** Why a texture can't be used, in Korean for the console, or null when it is fine. */
    public static String problem(byte[] png) {
        int[] size = pngSize(png);
        if (size == null) return "PNG 그림 파일이 아닙니다";
        int w = size[0], h = size[1];
        if (w != h) return "가로와 세로 크기가 같아야 합니다 (지금 " + w + "×" + h + ")";
        if (w < 16 || w > 512 || Integer.bitCount(w) != 1)
            return "크기는 16, 32, 64, 128, 256, 512 중 하나여야 합니다 (지금 " + w + "×" + h + ")";
        return null;
    }

    /** Builds all packs. Every texture must have a {@link #validId valid ID} and no {@link #problem}. */
    public static Packs build(List<Texture> textures) {
        List<Texture> sorted = new ArrayList<>(textures);
        sorted.sort(Comparator.comparing(Texture::id));
        Set<String> ids = new LinkedHashSet<>();
        for (Texture t : sorted) {
            if (!validId(t.id()) || problem(t.png()) != null || t.material() == null)
                throw new IllegalArgumentException("아이템 그림을 쓸 수 없습니다: " + t.id());
            if (!ids.add(t.id())) throw new IllegalArgumentException("같은 아이템 그림이 두 번 있습니다: " + t.id());
        }
        byte[] javaZip = zip(javaFiles(sorted));
        return new Packs(
                javaZip,
                digest(javaZip),
                zip(bedrockFiles(sorted)),
                json(geyserMappings(sorted)),
                Collections.unmodifiableSet(ids));
    }

    private static byte[] broadcastFile(String name) {
        try (var in = ItemPackBuilder.class.getResourceAsStream("/broadcast/" + name)) {
            if (in == null) throw new IOException("Missing broadcast resource: " + name);
            return in.readAllBytes();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Map<String, byte[]> javaFiles(List<Texture> textures) {
        Map<String, byte[]> files = new TreeMap<>();
        JsonObject pack = new JsonObject();
        pack.addProperty("description", "RAIBIT 곰솔제 아이템 그림");
        pack.addProperty("min_format", JAVA_PACK_FORMAT);
        pack.addProperty("max_format", JAVA_PACK_FORMAT);
        JsonObject meta = new JsonObject();
        meta.add("pack", pack);
        files.put("pack.mcmeta", json(meta));
        files.put("assets/" + NS + "/font/broadcast.json", broadcastFile("broadcast.json"));
        files.put("assets/" + NS + "/textures/font/broadcast.png", broadcastFile("broadcast.png"));
        for (Texture t : textures) {
            JsonObject model = new JsonObject();
            model.addProperty("type", "minecraft:model");
            model.addProperty("model", NS + ":item/" + t.id());
            JsonObject definition = new JsonObject();
            definition.add("model", model);
            files.put("assets/" + NS + "/items/" + t.id() + ".json", json(definition));

            JsonObject layers = new JsonObject();
            layers.addProperty("layer0", NS + ":item/" + t.id());
            JsonObject itemModel = new JsonObject();
            itemModel.addProperty("parent", t.handheld() ? "minecraft:item/handheld" : "minecraft:item/generated");
            itemModel.add("textures", layers);
            files.put("assets/" + NS + "/models/item/" + t.id() + ".json", json(itemModel));

            files.put("assets/" + NS + "/textures/item/" + t.id() + ".png", t.png());
        }
        return files;
    }

    private static Map<String, byte[]> bedrockFiles(List<Texture> textures) {
        Map<String, byte[]> files = new TreeMap<>();
        JsonObject data = new JsonObject();
        for (Texture t : textures) {
            JsonObject entry = new JsonObject();
            entry.addProperty("textures", bedrockTexturePath(t.id()));
            data.add(bedrockIcon(t.id()), entry);
            files.put(bedrockTexturePath(t.id()) + ".png", t.png());
        }
        JsonObject atlas = new JsonObject();
        atlas.addProperty("resource_pack_name", NS);
        atlas.addProperty("texture_name", "atlas.items");
        atlas.add("texture_data", data);
        files.put("textures/item_texture.json", json(atlas));

        // Bedrock clients cache a pack by UUID and version, so the version follows the pictures.
        JsonArray version = bedrockVersion(files);
        JsonObject header = new JsonObject();
        header.addProperty("name", "RAIBIT 곰솔제 아이템");
        header.addProperty("description", "ishsMinecraftRpg 아이템 그림");
        header.addProperty("uuid", BEDROCK_HEADER.toString());
        header.add("version", version);
        header.add("min_engine_version", ints(1, 20, 0));
        JsonObject module = new JsonObject();
        module.addProperty("type", "resources");
        module.addProperty("uuid", BEDROCK_MODULE.toString());
        module.add("version", version.deepCopy());
        JsonArray modules = new JsonArray();
        modules.add(module);
        JsonObject manifest = new JsonObject();
        manifest.addProperty("format_version", 2);
        manifest.add("header", header);
        manifest.add("modules", modules);
        files.put("manifest.json", json(manifest));
        return files;
    }

    private static JsonObject geyserMappings(List<Texture> textures) {
        Map<String, JsonArray> byJavaItem = new TreeMap<>();
        for (Texture t : textures) {
            JsonObject options = new JsonObject();
            options.addProperty("icon", bedrockIcon(t.id()));
            options.addProperty("display_handheld", t.handheld());
            JsonObject definition = new JsonObject();
            definition.addProperty("type", "definition");
            definition.addProperty("model", NS + ":" + t.id());
            definition.addProperty("bedrock_identifier", NS + ":" + t.id());
            String name = plainName(t.name());
            if (!name.isEmpty()) definition.addProperty("display_name", name);
            definition.add("bedrock_options", options);
            byJavaItem
                    .computeIfAbsent(
                            "minecraft:" + t.material().name().toLowerCase(Locale.ROOT), k -> new JsonArray())
                    .add(definition);
        }
        JsonObject items = new JsonObject();
        byJavaItem.forEach(items::add);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", 2);
        root.add("items", items);
        return root;
    }

    /** Key of the picture in Bedrock's item_texture.json, and the icon Geyser uses. */
    static String bedrockIcon(String id) {
        return NS + "." + id;
    }

    static String bedrockTexturePath(String id) {
        return "textures/items/" + NS + "/" + id;
    }

    static String plainName(String name) {
        return name == null ? "" : COLOR.matcher(name).replaceAll("").trim();
    }

    /** Bedrock keeps each version part in 16 bits, and a client that gets a larger one drops the connection. */
    private static JsonArray bedrockVersion(Map<String, byte[]> files) {
        MessageDigest sha = sha1();
        files.forEach(
                (path, bytes) -> {
                    sha.update(path.getBytes(StandardCharsets.UTF_8));
                    sha.update(bytes);
                });
        byte[] h = sha.digest();
        int minor = 1 + (((h[0] & 0x7f) << 8) | (h[1] & 0xff));
        int patch = ((h[2] & 0xff) << 8) | (h[3] & 0xff);
        return ints(1, minor, patch);
    }

    private static JsonArray ints(int... values) {
        JsonArray array = new JsonArray();
        for (int v : values) array.add(v);
        return array;
    }

    private static byte[] json(JsonObject object) {
        return (JSON.toJson(object) + "\n").getBytes(StandardCharsets.UTF_8);
    }

    public static byte[] zip(Map<String, byte[]> files) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            for (var e : new TreeMap<>(files).entrySet()) {
                ZipEntry entry = new ZipEntry(e.getKey());
                entry.setTimeLocal(ZIP_TIME);
                zip.putNextEntry(entry);
                zip.write(e.getValue());
                zip.closeEntry();
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return out.toByteArray();
    }

    public static byte[] digest(byte[] bytes) {
        return sha1().digest(bytes);
    }

    private static MessageDigest sha1() {
        try {
            return MessageDigest.getInstance("SHA-1");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int readInt(byte[] b, int at) {
        return ((b[at] & 0xff) << 24) | ((b[at + 1] & 0xff) << 16) | ((b[at + 2] & 0xff) << 8) | (b[at + 3] & 0xff);
    }
}
