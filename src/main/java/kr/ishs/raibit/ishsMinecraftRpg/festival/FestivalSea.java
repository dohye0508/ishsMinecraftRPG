package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.HeightMap;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

/**
 * Builds the sea that {@link FestivalSeabed} describes, a few chunks per tick. Inside {@code sea.area}:
 *
 * <ul>
 *   <li>everything outside the {@code island} outline is cut away and replaced by the sea: bedrock on
 *       the lowest layer, stone, the floor, its plants, and water up to {@code sea.level};
 *   <li>under the main island, empty space down to the bottom of the world is filled with stone;
 *   <li>the outermost ring is barrier instead of water, so the sea cannot run off into the void.
 * </ul>
 *
 * Blocks are placed without physics: the water stands still and nothing that is cut away drops as an
 * item. A base island that stands (its beacon is there) is left alone with the water around it.
 */
final class FestivalSea extends BukkitRunnable {
    private static final int CHUNKS_PER_TICK = 2;

    private final Plugin plugin;
    private final World world;
    private final FestivalSettings settings;
    private final CommandSender sender;
    private final BooleanSupplier stillWaiting;
    private final Runnable whenDone;
    private final List<int[]> chunks = new ArrayList<>();
    /** The clubs whose island stood when the job began. */
    private final Set<String> standing = new HashSet<>();
    private final Map<String, BlockData> data = new HashMap<>();
    private final BlockData air = Material.AIR.createBlockData();
    private final BlockData bedrock = Material.BEDROCK.createBlockData();
    private final BlockData barrier = Material.BARRIER.createBlockData();
    private int next, skipped;
    private long cut, changed, plants, entities;

    FestivalSea(
            Plugin plugin,
            World world,
            FestivalSettings settings,
            CommandSender sender,
            BooleanSupplier stillWaiting,
            Runnable whenDone) {
        this.plugin = plugin;
        this.world = world;
        this.settings = settings;
        this.sender = sender;
        this.stillWaiting = stillWaiting;
        this.whenDone = whenDone;
        for (var base : settings.bases.entrySet())
            if (base.getValue().core().block(world).getType() == Material.BEACON) standing.add(base.getKey());
        var area = settings.sea.area();
        for (int cx = area.minX() >> 4; cx <= area.maxX() >> 4; cx++)
            for (int cz = area.minZ() >> 4; cz <= area.maxZ() >> 4; cz++)
                chunks.add(new int[] {cx, cz});
    }

    /** Whether the world has room under {@code sea.level} for the deepest part of the sea. */
    static boolean fits(World world, FestivalSettings settings) {
        return settings.sea.level() - FestivalSeabed.deepest(settings) - FestivalSeabed.UNDER_FLOOR
                >= world.getMinHeight();
    }

    @Override
    public void run() {
        if (!stillWaiting.getAsBoolean()) {
            done("경기가 시작되어 바다 작업을 멈췄습니다. /축제 초기화 확인 뒤에 /축제 바다 확인 을 다시 실행하세요. ");
            return;
        }
        for (int n = 0, checked = 0; n < CHUNKS_PER_TICK && checked < 16 && next < chunks.size(); next++, checked++) {
            int[] spot = chunks.get(next);
            // An ungenerated chunk would come out of the world generator as real terrain.
            if (!world.isChunkGenerated(spot[0], spot[1])) {
                skipped++;
                continue;
            }
            n++;
            fill(world.getChunkAt(spot[0], spot[1]));
        }
        if (next % 400 < CHUNKS_PER_TICK && next < chunks.size())
            sender.sendMessage("바다 작업 중... " + next * 100 / chunks.size() + "%");
        if (next >= chunks.size()) done("");
    }

    private void fill(Chunk chunk) {
        int bottom = world.getMinHeight();
        int level = settings.sea.level();
        BlockData stone = block(FestivalSeabed.STONE), water = block(FestivalSeabed.WATER);
        boolean cutAny = false;
        for (int dx = 0; dx < 16; dx++)
            for (int dz = 0; dz < 16; dz++) {
                int x = (chunk.getX() << 4) + dx, z = (chunk.getZ() << 4) + dz;
                FestivalSeabed.Column column = FestivalSeabed.column(settings, x, z);
                switch (column.kind()) {
                    case OUTSIDE -> {}
                    case RIM -> {
                        for (int y = bottom; y <= level; y++) put(chunk.getBlock(dx, y, dz), barrier);
                    }
                    case LAND -> {
                        put(chunk.getBlock(dx, bottom, dz), bedrock);
                        for (int y = bottom + 1; y <= level; y++) {
                            Block b = chunk.getBlock(dx, y, dz);
                            if (!b.getType().isAir()) break;
                            b.setBlockData(stone, false);
                            changed++;
                        }
                    }
                    case SEA -> {
                        if (FestivalSeabed.onStandingIsland(settings, x, z, standing)) continue;
                        for (int y = world.getHighestBlockYAt(x, z, HeightMap.WORLD_SURFACE); y > level; y--) {
                            Block b = chunk.getBlock(dx, y, dz);
                            if (b.getType().isAir()) continue;
                            b.setBlockData(air, false);
                            cut++;
                            cutAny = true;
                        }
                        int top = level - column.depth();
                        String ground = column.ground();
                        boolean loose = ground.endsWith("_coral_block") || ground.endsWith("mossy_cobblestone");
                        BlockData under = loose ? block("minecraft:" + settings.sea.floor().name().toLowerCase()) : block(ground);
                        put(chunk.getBlock(dx, bottom, dz), bedrock);
                        for (int y = bottom + 1; y < top - 1; y++) put(chunk.getBlock(dx, y, dz), stone);
                        put(chunk.getBlock(dx, top - 1, dz), under);
                        put(chunk.getBlock(dx, top, dz), block(ground));
                        List<String> above = column.above();
                        for (int y = top + 1; y <= level; y++) {
                            int i = y - top - 1;
                            put(chunk.getBlock(dx, y, dz), i < above.size() ? block(above.get(i)) : water);
                        }
                        if (!above.isEmpty() && !above.get(0).equals(FestivalSeabed.BUBBLES)) plants++;
                    }
                }
            }
        if (!cutAny) return;
        // Paintings, item frames, mobs and the like that stood on the land that is now sea.
        for (Entity e : chunk.getEntities()) {
            if (e instanceof Player || e.hasMetadata("NPC")) continue;
            var at = e.getLocation();
            if (FestivalSeabed.column(settings, at.getBlockX(), at.getBlockZ()).kind() != FestivalSeabed.Kind.SEA)
                continue;
            e.remove();
            entities++;
        }
    }

    private BlockData block(String text) {
        return data.computeIfAbsent(text, Bukkit::createBlockData);
    }

    private void put(Block b, BlockData wanted) {
        if (b.getType() == wanted.getMaterial() && b.getBlockData().equals(wanted)) return;
        b.setBlockData(wanted, false);
        changed++;
    }

    private void done(String why) {
        cancel();
        whenDone.run();
        String message =
                why
                        + "바다 작업 결과: 수면 위로 깎아 낸 블록 "
                        + cut
                        + "개, 바꾼 블록 "
                        + changed
                        + "개, 해초·산호·바위가 놓인 칸 "
                        + plants
                        + "개, 치운 엔티티 "
                        + entities
                        + "개"
                        + (skipped > 0 ? ", 아직 생성되지 않아 건너뛴 청크 " + skipped + "개" : "")
                        + (standing.isEmpty() ? "" : ". 이미 서 있는 거점 섬(" + String.join(", ", standing) + ") 주변은 건드리지 않았습니다")
                        + ".";
        plugin.getLogger().info(message);
        sender.sendMessage(message);
    }
}
