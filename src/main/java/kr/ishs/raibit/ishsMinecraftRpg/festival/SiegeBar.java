package kr.ishs.raibit.ishsMinecraftRpg.festival;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Health bars floating over the beacons of bases under attack, visible to everyone nearby. */
final class SiegeBar {
    private static final int SEGMENTS = 20;
    private static final String SEGMENT = "▌";
    private static final float SCALE = 1.6f;
    /** Toward the viewer, so the beacon's beam does not cover the middle of the bar. */
    private static final float IN_FRONT = .6f;

    private record Shown(TextDisplay display, Component text) {}

    private final Map<String, Shown> shown = new HashMap<>();

    /** Shows {@code text} over the base whose beacon's middle is {@code core}. */
    void show(String team, Location core, Component text) {
        Shown had = shown.get(team);
        if (had != null && had.display.isValid()) {
            if (had.text.equals(text)) return;
            had.display.text(text);
            shown.put(team, new Shown(had.display, text));
            return;
        }
        shown.remove(team);
        // Nobody is near an unloaded base. The display is not saved, so it comes back with its chunk.
        if (!core.getWorld().isChunkLoaded(core.getBlockX() >> 4, core.getBlockZ() >> 4)) return;
        // Just above the glass on top of the beacon; the text grows upward from there.
        TextDisplay display = core.getWorld().spawn(core.clone().add(0, 1.8, 0), TextDisplay.class, d -> {
            d.setPersistent(false);
            d.setBillboard(Display.Billboard.CENTER);
            d.setAlignment(TextDisplay.TextAlignment.CENTER);
            d.setShadowed(true);
            d.setBackgroundColor(Color.fromARGB(110, 0, 0, 0));
            d.setBrightness(new Display.Brightness(15, 15));
            d.setViewRange(1.5f);
            d.setTransformation(new Transformation(new Vector3f(0, 0, IN_FRONT), new AxisAngle4f(),
                    new Vector3f(SCALE, SCALE, SCALE), new AxisAngle4f()));
            d.text(text);
        });
        shown.put(team, new Shown(display, text));
    }

    void hide(String team) {
        Shown had = shown.remove(team);
        if (had != null) had.display.remove();
    }

    void clear() {
        List.copyOf(shown.keySet()).forEach(this::hide);
    }

    /** Any damage empties a segment, and a standing base keeps at least one. */
    static int filled(int hp, int max) {
        if (hp <= 0 || max <= 0) return 0;
        return hp >= max ? SEGMENTS : Math.max(1, (int) ((long) hp * SEGMENTS / max));
    }

    /** Base name, bar and health; {@code dealt} is the damage of a hit moments ago, or 0. */
    static Component text(String team, NamedTextColor color, int hp, int max, int dealt) {
        int filled = filled(hp, max);
        var text = Component.text()
                .append(Component.text(team + (hp > 0 ? " 거점" : " 거점 함락"), color, TextDecoration.BOLD))
                .appendNewline()
                .append(Component.text(SEGMENT.repeat(filled), color))
                .append(Component.text(SEGMENT.repeat(SEGMENTS - filled), NamedTextColor.DARK_GRAY))
                .appendNewline()
                .append(Component.text(hp + " / " + max, NamedTextColor.WHITE));
        if (dealt > 0) text.append(Component.text("  -" + dealt, NamedTextColor.RED, TextDecoration.BOLD));
        return text.build();
    }
}
