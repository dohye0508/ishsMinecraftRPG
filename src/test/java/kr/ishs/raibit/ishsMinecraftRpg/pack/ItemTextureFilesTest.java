package kr.ishs.raibit.ishsMinecraftRpg.pack;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.bukkit.configuration.ConfigurationSection;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** configs/ishsMinecraftRpg/textures 의 그림이 items.yml 아이템과 이어지고 쓸 수 있는 PNG 인지 검사한다. */
class ItemTextureFilesTest {

    private static final Path TEXTURES = Path.of("configs", "ishsMinecraftRpg", "textures");

    @Test
    void everyPictureBelongsToAnItemAndIsUsable() throws IOException {
        if (!Files.isDirectory(TEXTURES)) return;
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        Set<String> ids = items == null ? Set.of() : items.getKeys(false);
        List<String> problems = new ArrayList<>();
        try (Stream<Path> files = Files.list(TEXTURES)) {
            for (Path file : files.sorted().toList()) {
                String name = file.getFileName().toString();
                if (!name.endsWith(".png")) {
                    problems.add(name + ": textures 폴더에는 .png 그림만 넣습니다");
                    continue;
                }
                String id = name.substring(0, name.length() - 4);
                if (!ItemPackBuilder.validId(id) || !ids.contains(id))
                    problems.add(name + ": items.yml 에 '" + id + "' 아이템이 없습니다 (파일 이름 = 아이템 ID)");
                String problem = ItemPackBuilder.problem(Files.readAllBytes(file));
                if (problem != null) problems.add(name + ": " + problem);
            }
        }
        assertTrue(problems.isEmpty(), "아이템 그림 문제:\n" + String.join("\n", problems));
    }
}
