package kr.ishs.raibit.ishsMinecraftRpg.festival;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class BroadcastCaptionTest {
    @Test
    void everyAllowedNameCharacterHasAGlyph() throws Exception {
        String allowed = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789_.+-";
        var glyphs = new StringBuilder("\ue002");
        try (var in = new InputStreamReader(getClass().getResourceAsStream("/broadcast/broadcast.json"), StandardCharsets.UTF_8)) {
            for (var provider : JsonParser.parseReader(in).getAsJsonObject().getAsJsonArray("providers"))
                if (provider.getAsJsonObject().has("chars"))
                    for (var row : provider.getAsJsonObject().getAsJsonArray("chars")) glyphs.append(row.getAsString());
        }
        String caption = BroadcastCaption.label(BroadcastCaption.name(allowed, "WIN", true) + " 100%  VS  ", true);
        for (char c : caption.toCharArray()) assertTrue(glyphs.indexOf(String.valueOf(c)) >= 0, "글꼴에 없는 글자: " + (int) c);
    }

    @Test
    void undrawableNamesFallBackToTheClub() {
        assertEquals("WIN", BroadcastCaption.name("+홍길동", "WIN", true));
        assertEquals("+홍길동", BroadcastCaption.name("+홍길동", "WIN", false));
    }
}
