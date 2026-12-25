package kr.ishs.raibit.ishsMinecraftRpg.plan;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.KeybindComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 지도 안내 문구의 {key} 와 {sizes} */
class FloorMapTextTest {

    private static List<Component> parts(Component c) {
        List<Component> out = new ArrayList<>(List.of(c));
        for (Component child : c.children()) out.addAll(parts(child));
        return out;
    }

    private static String plain(Component c) {
        StringBuilder s = new StringBuilder();
        for (Component part : parts(c)) {
            if (part instanceof TextComponent t) s.append(t.content());
            else if (part instanceof KeybindComponent k) s.append('<').append(k.keybind()).append('>');
        }
        return s.toString();
    }

    @Test
    void keyIsThePlayersOwnBindingOnJavaAndTheCommandOnBedrock() {
        assertEquals("켜기: <key.sneak> + <key.swapOffhand> 또는", plain(FloorMap.text("§f켜기: §a{key}§f 또는", false)));
        assertEquals("켜기: /지도 또는", plain(FloorMap.text("§f켜기: §a{key}§f 또는", true)));
    }

    @Test
    void everySizeCanBeClicked() {
        Component line = FloorMap.text("§f크기: §b{sizes}", false);
        assertEquals("크기: [크게] [보통] [작게]", plain(line).trim());
        List<ClickEvent> clicks = parts(line).stream().map(Component::clickEvent).filter(java.util.Objects::nonNull).toList();
        assertEquals(List.of(ClickEvent.runCommand("/지도 크게"), ClickEvent.runCommand("/지도 보통"), ClickEvent.runCommand("/지도 작게")), clicks);
        assertTrue(parts(line).stream().anyMatch(c -> NamedTextColor.AQUA.equals(c.color())), "문구에 적은 색이 남아야 한다");
    }
}
