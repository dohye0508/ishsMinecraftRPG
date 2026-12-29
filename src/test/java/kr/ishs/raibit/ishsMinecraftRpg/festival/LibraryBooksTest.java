package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.*;
import java.util.regex.Pattern;

/** 지혜의 샘 독서대 (festival.yml 의 library-books) */
class LibraryBooksTest {
    private static final int LINE_WIDTH = 114, LINES = 14;

    private static YamlConfiguration festival() {
        return TestSupport.plugin("festival.yml");
    }

    @Test
    void everyTopicHasItsOwnLectern() {
        List<FestivalSettings.Book> books = new FestivalSettings(festival()).library;
        assertEquals(List.of("이창봉창봉", "지혜지혜이야", "박영참도", "LOTTOL", "QUASAR", "WIN", "PLU", "LOGIC", "TNT"),
                books.stream().map(FestivalSettings.Book::title).toList());
    }

    @Test
    void everyPageFitsInTheBook() {
        for (var book : new FestivalSettings(festival()).library)
            for (String page : book.pages())
                assertTrue(lines(page) <= LINES, book.title() + " 책에서 넘치는 쪽 (" + lines(page) + "줄): " + page);
    }

    @Test
    void theBooksNameOnlyNpcsThatExist() {
        List<String> names = NpcConfig.parse(TestSupport.plugin("npcs.yml"), null).values().stream()
                .map(npc -> npc.name.replaceAll("[&§].", "")).toList();
        Pattern quoted = Pattern.compile("‘([^’]+)’");
        for (var book : new FestivalSettings(festival()).library)
            for (String page : book.pages())
                for (var m = quoted.matcher(page); m.find(); ) {
                    String name = m.group(1);
                    assertTrue(names.stream().anyMatch(n -> n.contains(name)), book.title() + " 책의 NPC 가 npcs.yml 에 없습니다: " + name);
                }
    }

    @Test
    void plannerMistakesAreRejectedWithTheTopicName() {
        assertEquals("[X, Y, Z]", reject("at", List.of(249, -34), "[X, Y, Z]"));
        assertEquals("겹치지", reject("at", List.of(249, -34, 134), "겹치지"));
        assertEquals("겹치지", reject("at", List.of(9000, -34, 134), "겹치지"));
        assertEquals("facing", reject("facing", "up", "facing"));
        assertEquals("pages", reject("pages", List.of(), "pages"));
        assertEquals("title", reject("title", "", "title"));
    }

    private static String reject(String key, Object value, String word) {
        YamlConfiguration config = festival();
        List<Map<?, ?>> books = new ArrayList<>(config.getMapList("library-books"));
        Map<Object, Object> first = new LinkedHashMap<>(books.getFirst());
        first.put(key, value);
        books.set(0, first);
        config.set("library-books", books);
        String message = assertThrows(IllegalArgumentException.class, () -> new FestivalSettings(config)).getMessage();
        return message.contains(word) ? word : message;
    }

    /** 게임처럼 낱말 단위로 줄을 바꿔 센 줄 수. 폭은 실제보다 조금 넓게 잡는다. */
    private static int lines(String page) {
        int lines = 0;
        for (String line : page.replaceAll("§.", "").split("\n", -1)) {
            lines++;
            int x = 0;
            for (String word : line.split("(?<= )")) {
                int w = word.stripTrailing().chars().map(LibraryBooksTest::width).sum();
                if (x > 0 && x + w > LINE_WIDTH) {
                    lines++;
                    x = 0;
                }
                for (int c : word.chars().toArray()) {
                    if (x + width(c) > LINE_WIDTH && c != ' ') {
                        lines++;
                        x = 0;
                    }
                    x += width(c);
                }
            }
        }
        return lines;
    }

    private static int width(int c) {
        return c == ' ' ? 4 : c < 128 ? 6 : 9;
    }
}
