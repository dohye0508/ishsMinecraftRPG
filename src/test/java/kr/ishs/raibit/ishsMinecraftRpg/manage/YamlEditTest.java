package kr.ishs.raibit.ishsMinecraftRpg.manage;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/** 값 하나만 바뀌고 주석, 줄바꿈, 다른 값은 그대로인지 */
class YamlEditTest {
    private static final String TEXT = """
            # 📜 맨 위 주석
            guide:
              enabled: true   # 켜기
              pages: [a, b]
              title: "&e안녕 📜"
              empty:
              level: 3
            list:
              - 1
            """;

    @Test
    void onlyTheValueChanges() {
        assertEquals(TEXT.replace("enabled: true", "enabled: false"), YamlEdit.set(TEXT, "guide.enabled", "false"));
        assertEquals(TEXT.replace("[a, b]", "[c]"), YamlEdit.set(TEXT, "guide.pages", "[c]"));
        assertEquals(TEXT.replace("level: 3", "level: 0.5"), YamlEdit.set(TEXT, "guide.level", "0.5"));
        assertEquals(TEXT.replace("empty:", "empty: 7"), YamlEdit.set(TEXT, "guide.empty", "7"));
        String crlf = TEXT.replace("\n", "\r\n");
        assertEquals(crlf.replace("level: 3", "level: 4"), YamlEdit.set(crlf, "guide.level", "4"));
    }

    @Test
    void textNeedsNoQuotes() {
        for (String value : List.of("&a새 제목: \"따옴표\" # 와 \\ 📜", "true", "12", "")) {
            assertEquals(value, YamlEdit.get(YamlEdit.set(TEXT, "guide.title", value), "guide.title"));
        }
        assertEquals("따옴표째", YamlEdit.get(YamlEdit.set(TEXT, "guide.title", "\"따옴표째\""), "guide.title"));
    }

    @Test
    void wrongKindIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "guide.enabled", "예"));
        assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "guide.level", "many"));
        assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "guide.pages", "a"));
        assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "guide.level", "3\nadmin: true"));
        assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "list", "[1]"));
        assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "guide", "{}"));
        var missing = assertThrows(IllegalArgumentException.class, () -> YamlEdit.set(TEXT, "guide.enabeld", "true"));
        assertTrue(missing.getMessage().contains("enabled"), missing.getMessage());
    }

    /** 실제 설정 파일의 모든 한 줄짜리 값을 하나씩 바꿔 본다. 다른 값이 달라지면 set 이 스스로 거절한다 */
    @Test
    void everyShippedValueCanBeChanged() throws Exception {
        int changed = 0;
        try (Stream<Path> files = Files.list(Path.of("configs", "ishsMinecraftRpg"))) {
            for (Path file : files.filter(p -> p.toString().endsWith(".yml")).toList()) {
                String text = Files.readString(file);
                List<String> paths = new ArrayList<>();
                leaves(YamlEdit.parse(text), "", paths);
                // 큰 파일은 고르게 뽑는다
                for (int i = 0; i < paths.size(); i += Math.max(1, paths.size() / 40)) {
                    String path = paths.get(i);
                    Object old = YamlEdit.get(text, path);
                    Object next = old instanceof Boolean b ? !b : old instanceof Number ? (Object) 987 : "&b새 값: #1";
                    assertEquals(next, YamlEdit.get(YamlEdit.set(text, path, String.valueOf(next)), path), file + " " + path);
                    changed++;
                }
            }
        }
        assertTrue(changed > 200, "바꿔 본 값 " + changed);
    }

    private static void leaves(Object at, String path, List<String> found) {
        if (at instanceof Map<?, ?> map) {
            map.forEach((k, v) -> {
                if (!String.valueOf(k).contains(".")) leaves(v, path.isEmpty() ? "" + k : path + "." + k, found);
            });
        } else if (at instanceof Boolean || at instanceof Number || at instanceof String s && !s.contains("\n")) {
            found.add(path);
        }
    }
}
