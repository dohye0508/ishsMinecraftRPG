package kr.ishs.raibit.ishsMinecraftRpg.npc;

import org.bukkit.configuration.file.YamlConfiguration;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** 교감선생님 모형의 여섯 큐브. 크기와 부품 스킨은 jar 안 vice-model.json 이 정한다. */
final class ViceModel {
    static final float UNIT = 0.9375f / 16; // 기본 플레이어 렌더러의 픽셀 한 칸

    private ViceModel() {}

    record Part(String name, float x, float y, float z, float width, float height, float depth,
                String texture, String signature) {}

    static List<Part> parts(NpcConfig.Npc def) {
        try (InputStreamReader reader = new InputStreamReader(Objects.requireNonNull(
                ViceModel.class.getResourceAsStream("/vice-model.json")), StandardCharsets.UTF_8)) {
            YamlConfiguration cfg = YamlConfiguration.loadConfiguration(reader);
            List<Part> parts = new ArrayList<>();
            for (String name : List.of("head", "body", "arm", "leg")) {
                List<Float> box = cfg.getFloatList(name);
                String path = "textures." + name + ".";
                String texture = name.equals("head") ? def.skinTexture : cfg.getString(path + "skin-texture", "");
                String signature = name.equals("head") ? def.skinSignature : cfg.getString(path + "skin-signature", "");
                if (box.size() != 6 || NpcConfig.checkCustomSkin(texture, signature) != null) {
                    throw new IllegalStateException("vice-model.json: " + name);
                }
                for (int sign : box.get(0) == 0f ? new int[]{1} : new int[]{-1, 1}) {
                    parts.add(new Part(name, sign * box.get(0), box.get(1), box.get(2), box.get(3), box.get(4), box.get(5), texture, signature));
                }
            }
            return parts;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
