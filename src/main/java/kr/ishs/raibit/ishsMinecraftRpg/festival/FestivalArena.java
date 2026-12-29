package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.HangingSign;
import org.bukkit.block.Lectern;
import org.bukkit.block.sign.Side;
import org.bukkit.block.data.BlockData;
import org.bukkit.block.data.Directional;
import org.bukkit.block.data.Rotatable;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;

import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Explicit, idempotent rehearsal construction. Check the whole footprint before changing blocks.
 */
public final class FestivalArena {
    private static final String BOOK_AUTHOR = "RAIBIT 도서부";

    private FestivalArena() {}

    /**
     * The blocks of the six base islands. With a sea they are the islands of {@link FestivalIsland};
     * without one, the plain floating pads of the first rehearsals.
     */
    private static Map<Block, BlockData> islands(World world, FestivalSettings settings) {
        Map<Block, BlockData> blocks = new LinkedHashMap<>();
        for (var entry : settings.bases.entrySet()) {
            FestivalSettings.Base base = entry.getValue();
            var c = base.core();
            if (settings.sea != null) {
                // The jetty points at the main island, or at the school when no outline is set.
                double towardX, towardZ;
                if (settings.island != null) {
                    towardX = settings.island.centerX() - c.x();
                    towardZ = settings.island.centerZ() - c.z();
                } else {
                    towardX = (settings.school.minX() + settings.school.maxX()) / 2.0 - c.x();
                    towardZ = (settings.school.minZ() + settings.school.maxZ()) / 2.0 - c.z();
                }
                FestivalIsland.plan(entry.getKey(), base.color().name(), towardX, towardZ, settings.sea.depth())
                        .forEach(
                                (at, text) ->
                                        blocks.put(
                                                world.getBlockAt(c.x() + at.x(), c.y() + at.y(), c.z() + at.z()),
                                                Bukkit.createBlockData(text)));
                continue;
            }
            for (int dx = -5; dx <= 5; dx++)
                for (int dz = -5; dz <= 5; dz++) {
                    int distance = dx * dx + dz * dz;
                    if (distance > 30) continue;
                    blocks.put(
                            world.getBlockAt(c.x() + dx, c.y() - 1, c.z() + dz),
                            (distance >= 22 ? base.color() : Material.SMOOTH_STONE).createBlockData());
                    if (distance <= 16)
                        blocks.put(
                                world.getBlockAt(c.x() + dx, c.y() - 2, c.z() + dz),
                                Material.STONE.createBlockData());
                    if (distance <= 5)
                        blocks.put(
                                world.getBlockAt(c.x() + dx, c.y() - 3, c.z() + dz),
                                Material.ANDESITE.createBlockData());
                }
            blocks.put(c.block(world), Material.BEACON.createBlockData());
        }
        return blocks;
    }

    public static void install(World world, FestivalSettings settings, NamespacedKey hintBook) {
        Map<Block, BlockData> blocks = islands(world, settings);
        blocks.put(settings.portal.block(world), Material.LODESTONE.createBlockData());
        for (var book : settings.library) blocks.put(book.at().block(world), lectern(book));
        // Only air and sea water are built over.
        for (var entry : blocks.entrySet()) {
            Block b = entry.getKey();
            Material type = b.getType();
            if (!type.isAir() && type != Material.WATER && type != entry.getValue().getMaterial())
                throw new IllegalArgumentException(
                        "기존 블록과 겹칩니다. 위치 " + b.getX() + " " + b.getY() + " " + b.getZ());
        }
        for (var entry : blocks.entrySet())
            if (entry.getKey().getType() != entry.getValue().getMaterial())
                entry.getKey().setBlockData(entry.getValue(), false);
        refreshLibrary(world, settings, hintBook);
    }

    /**
     * Takes the six base islands away again, leaving the school portal and the lectern. Only blocks
     * that still are what {@link #install} placed are removed. Returns how many.
     */
    public static int remove(World world, FestivalSettings settings) {
        int removed = 0;
        for (var entry : islands(world, settings).entrySet()) {
            Block b = entry.getKey();
            if (b.getType() != entry.getValue().getMaterial()) continue;
            boolean underwater = settings.sea != null && b.getY() <= settings.sea.level();
            b.setType(underwater ? Material.WATER : Material.AIR, false);
            removed++;
        }
        return removed;
    }

    private static BlockData lectern(FestivalSettings.Book book) {
        Directional data = (Directional) Material.LECTERN.createBlockData();
        data.setFacing(book.facing());
        return data;
    }

    /**
     * Puts every {@code library-books} entry on its lectern, with a title sign hanging above. An empty
     * spot gets a new lectern. Returns the spots that hold another block or someone else's book, which
     * are left alone.
     */
    static List<FestivalSettings.Point> refreshLibrary(World world, FestivalSettings settings, NamespacedKey hintBook) {
        List<FestivalSettings.Point> blocked = new ArrayList<>();
        for (var book : settings.library) {
            Block block = book.at().block(world);
            if (block.isEmpty()) block.setBlockData(lectern(book), false);
            if (block.getState() instanceof Lectern lectern && fill(lectern, book, hintBook)) hangTitle(block, book);
            else blocked.add(book.at());
        }
        return blocked;
    }

    private static boolean fill(Lectern lectern, FestivalSettings.Book entry, NamespacedKey hintBook) {
        ItemStack existing = lectern.getInventory().getItem(0);
        ItemStack book = existing == null ? new ItemStack(Material.WRITTEN_BOOK) : existing.clone();
        if (book.getType() != Material.WRITTEN_BOOK
                || !(book.getItemMeta() instanceof BookMeta meta)) return false;
        if (existing != null && !meta.getPersistentDataContainer().has(hintBook, PersistentDataType.BYTE)) return false;
        if (existing != null && entry.title().equals(meta.getTitle()) && meta.getPages().equals(entry.pages())) return true;
        meta.setTitle(entry.title());
        meta.setAuthor(BOOK_AUTHOR);
        meta.setPages(entry.pages());
        meta.getPersistentDataContainer().set(hintBook, PersistentDataType.BYTE, (byte) 1);
        book.setItemMeta(meta);
        lectern.getInventory().setItem(0, book);
        return true;
    }

    /** The sign needs a ceiling three blocks above the lectern; without one there is no sign. */
    private static void hangTitle(Block lectern, FestivalSettings.Book book) {
        Block block = lectern.getRelative(0, 2, 0);
        if (block.isEmpty() && block.getRelative(0, 1, 0).getType().isSolid()) {
            Rotatable data = (Rotatable) Material.OAK_HANGING_SIGN.createBlockData();
            data.setRotation(book.facing());
            block.setBlockData(data, false);
        }
        if (block.getType() != Material.OAK_HANGING_SIGN || !(block.getState() instanceof HangingSign sign)) return;
        for (Side side : Side.values()) {
            sign.getSide(side).line(1, Component.text(book.title()));
            sign.getSide(side).setColor(DyeColor.WHITE);
            sign.getSide(side).setGlowingText(true);
        }
        sign.setWaxed(true);
        sign.update(false, false);
    }

    public static boolean ready(World world, FestivalSettings settings) {
        if (settings.portal.block(world).getType() != Material.LODESTONE) return false;
        for (var b : settings.bases.values()) {
            Block feet = b.home().block(world);
            if (b.core().block(world).getType() != Material.BEACON
                    || !feet.isPassable()
                    || !feet.getRelative(0, 1, 0).isPassable()
                    || !feet.getRelative(0, -1, 0).getType().isSolid()) return false;
        }
        return true;
    }

    public static void showBoundary(Player p, FestivalSettings s) {
        var a = s.school;
        Location l = p.getLocation();
        int x = l.getBlockX(), y = l.getBlockY(), z = l.getBlockZ();
        double py = y + .4;
        int minX = a.minX(), maxX1 = a.maxX() + 1;
        int minZ = a.minZ(), maxZ1 = a.maxZ() + 1;
        if (Math.abs(minX - x) <= 9) {
            int start = Math.max(z - 7, minZ), end = Math.min(z + 7, maxZ1);
            for (int v = start; v <= end; v += 2)
                p.spawnParticle(Particle.END_ROD, minX, py, v, 1, 0, 0, 0, 0);
        }
        if (Math.abs(maxX1 - x) <= 9) {
            int start = Math.max(z - 7, minZ), end = Math.min(z + 7, maxZ1);
            for (int v = start; v <= end; v += 2)
                p.spawnParticle(Particle.END_ROD, maxX1, py, v, 1, 0, 0, 0, 0);
        }
        if (Math.abs(minZ - z) <= 9) {
            int start = Math.max(x - 7, minX), end = Math.min(x + 7, maxX1);
            for (int v = start; v <= end; v += 2)
                p.spawnParticle(Particle.END_ROD, v, py, minZ, 1, 0, 0, 0, 0);
        }
        if (Math.abs(maxZ1 - z) <= 9) {
            int start = Math.max(x - 7, minX), end = Math.min(x + 7, maxX1);
            for (int v = start; v <= end; v += 2)
                p.spawnParticle(Particle.END_ROD, v, py, maxZ1, 1, 0, 0, 0, 0);
        }
        double dx = (s.portal.x() + .5) - l.getX();
        double dy = (s.portal.y() + .5) - l.getY();
        double dz = (s.portal.z() + .5) - l.getZ();
        if (dx * dx + dy * dy + dz * dz < 256)
            p.spawnParticle(
                    Particle.PORTAL,
                    s.portal.x() + .5,
                    s.portal.y() + 1.5,
                    s.portal.z() + .5,
                    22,
                    .35,
                    .6,
                    .35,
                    .1);
    }
}
