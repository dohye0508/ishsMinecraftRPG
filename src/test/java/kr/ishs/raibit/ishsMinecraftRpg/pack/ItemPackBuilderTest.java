package kr.ishs.raibit.ishsMinecraftRpg.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import org.bukkit.Material;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** 아이템 그림 리소스팩(자바·베드락)과 Geyser 매핑이 올바른 모양으로 만들어지는지 검사한다. */
class ItemPackBuilderTest {

    private static byte[] png(int w, int h, int rgb) {
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < w; x++) for (int y = 0; y < h; y++) image.setRGB(x, y, rgb);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    private static final byte[] RED = png(16, 16, 0xffcc2222);
    private static final byte[] BLUE = png(16, 16, 0xff2222cc);

    private static List<ItemPackBuilder.Texture> sample(byte[] canPicture) {
        return List.of(
                new ItemPackBuilder.Texture("win_can", Material.IRON_NUGGET, "§c깡통", false, canPicture),
                new ItemPackBuilder.Texture("legend_changbong", Material.TRIDENT, "&6이창봉창봉", true, BLUE));
    }

    private static Map<String, byte[]> unzip(byte[] zip) throws IOException {
        Map<String, byte[]> files = new TreeMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip))) {
            for (ZipEntry e; (e = in.getNextEntry()) != null; ) files.put(e.getName(), in.readAllBytes());
        }
        return files;
    }

    private static JsonObject json(byte[] bytes) {
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    @Test
    void pngChecksCatchWrongFilesAndSizes() {
        assertArrayEquals(new int[] {16, 16}, ItemPackBuilder.pngSize(RED));
        assertNull(ItemPackBuilder.problem(RED));
        assertNull(ItemPackBuilder.problem(png(32, 32, 0)));
        assertNotNull(ItemPackBuilder.problem("not a png".getBytes(StandardCharsets.UTF_8)));
        assertNotNull(ItemPackBuilder.problem(png(16, 32, 0)), "가로세로가 다르면 안 된다");
        assertNotNull(ItemPackBuilder.problem(png(20, 20, 0)), "16, 32, 64... 크기만 된다");
        assertNotNull(ItemPackBuilder.problem(png(8, 8, 0)), "16보다 작으면 안 된다");
    }

    @Test
    void javaPackPointsEachItemModelAtItsPicture() throws IOException {
        ItemPackBuilder.Packs packs = ItemPackBuilder.build(sample(RED));
        assertEquals(Set.of("win_can", "legend_changbong"), packs.ids());
        Map<String, byte[]> files = unzip(packs.javaZip());

        JsonObject pack = json(files.get("pack.mcmeta")).getAsJsonObject("pack");
        assertEquals(ItemPackBuilder.JAVA_PACK_FORMAT, pack.get("min_format").getAsInt());
        assertEquals(ItemPackBuilder.JAVA_PACK_FORMAT, pack.get("max_format").getAsInt());
        assertFalse(pack.has("supported_formats"), "1.21.9 이후 형식만 지원하는 팩에는 supported_formats 가 없어야 한다");

        JsonObject definition = json(files.get("assets/ishsrpg/items/win_can.json")).getAsJsonObject("model");
        assertEquals("minecraft:model", definition.get("type").getAsString());
        assertEquals("ishsrpg:item/win_can", definition.get("model").getAsString());

        JsonObject can = json(files.get("assets/ishsrpg/models/item/win_can.json"));
        assertEquals("minecraft:item/generated", can.get("parent").getAsString());
        assertEquals("ishsrpg:item/win_can", can.getAsJsonObject("textures").get("layer0").getAsString());
        JsonObject spear = json(files.get("assets/ishsrpg/models/item/legend_changbong.json"));
        assertEquals("minecraft:item/handheld", spear.get("parent").getAsString());

        assertArrayEquals(RED, files.get("assets/ishsrpg/textures/item/win_can.png"));
        assertArrayEquals(ItemPackBuilder.digest(packs.javaZip()), packs.javaSha1());
    }

    @Test
    void geyserMappingMatchesTheBedrockPack() throws IOException {
        ItemPackBuilder.Packs packs = ItemPackBuilder.build(sample(RED));
        Map<String, byte[]> bedrock = unzip(packs.bedrockPack());
        JsonObject atlas = json(bedrock.get("textures/item_texture.json"));
        assertEquals("atlas.items", atlas.get("texture_name").getAsString());
        JsonObject textures = atlas.getAsJsonObject("texture_data");

        JsonObject mappings = json(packs.geyserMappings());
        assertEquals(2, mappings.get("format_version").getAsInt());
        JsonArray nuggets = mappings.getAsJsonObject("items").getAsJsonArray("minecraft:iron_nugget");
        assertEquals(1, nuggets.size());
        JsonObject can = nuggets.get(0).getAsJsonObject();
        assertEquals("definition", can.get("type").getAsString());
        assertEquals("ishsrpg:win_can", can.get("model").getAsString(), "Geyser 는 자바 아이템의 item_model 로 그림을 찾는다");
        assertEquals("ishsrpg:win_can", can.get("bedrock_identifier").getAsString());
        assertEquals("깡통", can.get("display_name").getAsString(), "색상 코드는 빼야 한다");

        for (String javaItem : List.of("minecraft:iron_nugget", "minecraft:trident")) {
            JsonObject entry = mappings.getAsJsonObject("items").getAsJsonArray(javaItem).get(0).getAsJsonObject();
            String icon = entry.getAsJsonObject("bedrock_options").get("icon").getAsString();
            assertTrue(textures.has(icon), "Geyser 아이콘이 item_texture.json 에 있어야 한다: " + icon);
            String path = textures.getAsJsonObject(icon).get("textures").getAsString();
            assertTrue(bedrock.containsKey(path + ".png"), "베드락 팩에 그림 파일이 있어야 한다: " + path);
        }
        JsonObject spear = mappings.getAsJsonObject("items").getAsJsonArray("minecraft:trident").get(0).getAsJsonObject();
        assertTrue(spear.getAsJsonObject("bedrock_options").get("display_handheld").getAsBoolean());

        JsonObject header = json(bedrock.get("manifest.json")).getAsJsonObject("header");
        assertEquals(ItemPackBuilder.BEDROCK_HEADER.toString(), header.get("uuid").getAsString());
    }

    @Test
    void sameInputGivesTheSamePackSoPlayersDoNotDownloadAgain() {
        ItemPackBuilder.Packs a = ItemPackBuilder.build(sample(RED));
        ItemPackBuilder.Packs b = ItemPackBuilder.build(new ArrayList<>(sample(RED)).reversed());
        assertArrayEquals(a.javaZip(), b.javaZip());
        assertArrayEquals(a.javaSha1(), b.javaSha1());
        assertArrayEquals(a.bedrockPack(), b.bedrockPack());
        assertArrayEquals(a.geyserMappings(), b.geyserMappings());
    }

    @Test
    void changedPictureChangesTheHashAndTheBedrockVersion() throws IOException {
        ItemPackBuilder.Packs before = ItemPackBuilder.build(sample(RED));
        ItemPackBuilder.Packs after = ItemPackBuilder.build(sample(png(16, 16, 0xff22cc22)));
        assertFalse(Arrays.equals(before.javaSha1(), after.javaSha1()));
        JsonObject oldHeader = json(unzip(before.bedrockPack()).get("manifest.json")).getAsJsonObject("header");
        JsonObject newHeader = json(unzip(after.bedrockPack()).get("manifest.json")).getAsJsonObject("header");
        assertEquals(oldHeader.get("uuid"), newHeader.get("uuid"), "같은 팩으로 인식되어야 한다");
        assertNotEquals(oldHeader.get("version"), newHeader.get("version"), "베드락은 버전이 바뀌어야 새 그림을 받는다");
    }

    /** 베드락은 팩 버전의 각 자리를 16비트로 담는다. 넘치면 접속할 때 'Block' 오류로 끊긴다. */
    @Test
    void bedrockVersionNumbersFitInSixteenBits() throws IOException {
        for (int i = 0; i < 40; i++) {
            ItemPackBuilder.Packs packs = ItemPackBuilder.build(sample(png(16, 16, 0xff000000 | i * 6551)));
            JsonObject manifest = json(unzip(packs.bedrockPack()).get("manifest.json"));
            JsonArray version = manifest.getAsJsonObject("header").getAsJsonArray("version");
            assertEquals(3, version.size());
            version.forEach(n -> assertTrue(n.getAsInt() >= 0 && n.getAsInt() <= 0xffff, "팩 버전이 너무 큽니다: " + version));
            assertEquals(version, manifest.getAsJsonArray("modules").get(0).getAsJsonObject().get("version"));
        }
    }

    @Test
    void badIdsAndDuplicatesAreRejected() {
        assertTrue(ItemPackBuilder.validId("win_can"));
        assertFalse(ItemPackBuilder.validId("Win_Can"));
        assertFalse(ItemPackBuilder.validId("win can"));
        assertThrows(IllegalArgumentException.class, () -> ItemPackBuilder.build(List.of(
                new ItemPackBuilder.Texture("Win_Can", Material.IRON_NUGGET, "", false, RED))));
        assertThrows(IllegalArgumentException.class, () -> ItemPackBuilder.build(List.of(
                new ItemPackBuilder.Texture("win_can", Material.IRON_NUGGET, "", false, RED),
                new ItemPackBuilder.Texture("win_can", Material.IRON_NUGGET, "", false, BLUE))));
    }

    @Test
    void emptyInputBuildsNothing() {
        assertTrue(ItemPackBuilder.build(List.of()).isEmpty());
    }
}
