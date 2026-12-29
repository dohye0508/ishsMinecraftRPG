package kr.ishs.raibit.ishsMinecraftRpg.task;

import org.bukkit.ChatColor;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RpgUpdateTaskDiffTest {

    @Test
    @SuppressWarnings("deprecation")
    void uniquifyLinesDisambiguatesDuplicatesInOrder() {
        String r = ChatColor.RESET.toString();
        List<String> input = List.of("line", "", "line", "", "line");
        List<String> out = RpgUpdateTask.uniquifyLines(input);
        assertEquals(List.of("line", "", "line" + r, "" + r, "line" + r + r), out);
    }

    @Test
    void diffEntriesIsEmptyWhenIdentical() {
        List<String> lines = List.of("a", "b", "c");
        RpgUpdateTask.SidebarDiff diff = RpgUpdateTask.diffEntries(lines, lines);
        assertTrue(diff.removals().isEmpty());
        assertTrue(diff.updates().isEmpty());
    }

    @Test
    void diffEntriesComputesMinimalRemovalsAndUpdates() {
        List<String> prev = List.of("header", "hp: 10", "club: WIN", "footer");
        List<String> next = List.of("header", "hp: 12", "club: WIN", "footer");
        RpgUpdateTask.SidebarDiff sameLength = RpgUpdateTask.diffEntries(prev, next);
        assertEquals(List.of("hp: 10"), sameLength.removals());
        assertEquals(Map.of("hp: 12", 3), sameLength.updates());

        List<String> shifted = List.of("header", "hp: 12", "club: WIN");
        RpgUpdateTask.SidebarDiff removed = RpgUpdateTask.diffEntries(next, shifted);
        assertEquals(List.of("footer"), removed.removals());
        assertEquals(Map.of("header", 3, "hp: 12", 2, "club: WIN", 1), removed.updates());
    }
}
