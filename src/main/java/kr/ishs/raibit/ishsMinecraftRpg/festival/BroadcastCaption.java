package kr.ishs.raibit.ishsMinecraftRpg.festival;

import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextDecoration;

/** 중계 계정이 자바 아이템 팩을 받은 뒤에만 큰 자막을 쓴다. */
final class BroadcastCaption {
    private static final Key FONT = Key.key("ishsrpg", "broadcast");
    private static final char LIVE = '\ue000', PAD = '\ue001', JOIN = '\ue002';

    private BroadcastCaption() {}

    static Component render(String text, boolean loaded) {
        if (!loaded) {
            return Component.text("LIVE  ", NamedTextColor.RED, TextDecoration.BOLD)
                    .append(Component.text(text, NamedTextColor.WHITE));
        }
        return Component.text(label(text, true), NamedTextColor.WHITE).font(FONT).shadowColor(ShadowColor.none());
    }

    static String label(String text, boolean loaded) {
        if (!loaded) return "LIVE  " + text;
        // 글자마다 붙는 기본 여백 1칸을 빼서 배경이 이어지게 한다.
        String message = "  " + text + "  ";
        var strip = new StringBuilder().append(LIVE);
        for (int i = 0; i < message.length(); i++) {
            char c = message.charAt(i);
            strip.append(JOIN).append(c == ' ' ? PAD : c);
        }
        return strip.toString();
    }
}
