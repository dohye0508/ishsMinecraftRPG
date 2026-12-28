package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.block.Block;
import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * Blocks of the school map a quest is completed at instead of an NPC, such as a drawer to search or a
 * vending machine. The map keeps the blocks as they are; right-clicking any of them is one completion.
 *
 * @param place what players call this spot, such as "실험동 1층 화학약품실"
 */
record SchoolSpot(String place, List<FestivalSettings.Point> blocks) {
    /** Reads {@code quests.<id>.place} and {@code .blocks}, or null when the quest has neither. */
    static SchoolSpot read(ConfigurationSection quest, String id) {
        if (!quest.contains("blocks", true) && !quest.contains("place", true)) return null;
        String at = "quests." + id;
        String place = quest.getString("place", "");
        if (place.isBlank()) throw new IllegalArgumentException(at + ".place 에 장소 이름을 적으세요");
        List<FestivalSettings.Point> blocks = new ArrayList<>();
        List<?> written = quest.getList("blocks");
        if (written != null) for (Object p : written) blocks.add(FestivalSettings.Point.of(p, at + ".blocks"));
        if (blocks.isEmpty() || new LinkedHashSet<>(blocks).size() != blocks.size())
            throw new IllegalArgumentException(at + ".blocks 에 블록 좌표를 [[X, Y, Z], ...] 처럼 겹치지 않게 한 곳 이상 적으세요");
        return new SchoolSpot(place, List.copyOf(blocks));
    }

    boolean at(Block b) {
        return blocks.stream().anyMatch(p -> p.at(b));
    }
}
