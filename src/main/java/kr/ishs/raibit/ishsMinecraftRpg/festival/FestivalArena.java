package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Lectern;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.persistence.PersistentDataType;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Explicit, idempotent rehearsal construction. Check the whole footprint before changing blocks.
 */
public final class FestivalArena {
    private static final String BOOK_TITLE = "지혜의 샘";
    private static final String BOOK_AUTHOR = "RAIBIT 도서부";

    private FestivalArena() {}

    public static void install(World world, FestivalSettings settings, NamespacedKey hintBook) {
        Map<Block, Material> blocks = new LinkedHashMap<>();
        for (FestivalSettings.Base base : settings.bases.values()) {
            var c = base.core();
            for (int dx = -5; dx <= 5; dx++)
                for (int dz = -5; dz <= 5; dz++) {
                    int distance = dx * dx + dz * dz;
                    if (distance > 30) continue;
                    blocks.put(
                            world.getBlockAt(c.x() + dx, c.y() - 1, c.z() + dz),
                            distance >= 22 ? base.color() : Material.SMOOTH_STONE);
                    if (distance <= 16)
                        blocks.put(
                                world.getBlockAt(c.x() + dx, c.y() - 2, c.z() + dz),
                                Material.STONE);
                    if (distance <= 5)
                        blocks.put(
                                world.getBlockAt(c.x() + dx, c.y() - 3, c.z() + dz),
                                Material.ANDESITE);
                }
            blocks.put(c.block(world), Material.BEACON);
        }
        blocks.put(settings.portal.block(world), Material.LODESTONE);
        blocks.put(settings.library.block(world), Material.LECTERN);
        for (var entry : blocks.entrySet()) {
            Block b = entry.getKey();
            if (!b.getType().isAir() && b.getType() != entry.getValue())
                throw new IllegalArgumentException(
                        "기존 블록과 겹칩니다. 위치 " + b.getX() + " " + b.getY() + " " + b.getZ());
        }
        for (var entry : blocks.entrySet())
            if (entry.getKey().getType() != entry.getValue())
                entry.getKey().setType(entry.getValue(), false);
        refreshLibrary(world, settings, hintBook);
    }

    /**
     * Puts the current {@code library-pages} on the lectern. Returns false when the lectern is missing
     * or holds someone else's book, which is left alone.
     */
    static boolean refreshLibrary(World world, FestivalSettings settings, NamespacedKey hintBook) {
        if (!(settings.library.block(world).getState() instanceof Lectern lectern)) return false;
        ItemStack existing = lectern.getInventory().getItem(0);
        ItemStack book = existing == null ? new ItemStack(Material.WRITTEN_BOOK) : existing.clone();
        if (book.getType() != Material.WRITTEN_BOOK
                || !(book.getItemMeta() instanceof BookMeta meta)) return false;
        boolean marked = meta.getPersistentDataContainer().has(hintBook, PersistentDataType.BYTE);
        // Earlier festival builds identify their book by this author and title.
        if (existing != null
                && !marked
                && !(BOOK_AUTHOR.equals(meta.getAuthor()) && BOOK_TITLE.equals(meta.getTitle())))
            return false;
        if (marked && meta.getPages().equals(settings.libraryPages)) return true;
        meta.setTitle(BOOK_TITLE);
        meta.setAuthor(BOOK_AUTHOR);
        meta.setPages(settings.libraryPages);
        meta.getPersistentDataContainer().set(hintBook, PersistentDataType.BYTE, (byte) 1);
        book.setItemMeta(meta);
        lectern.getInventory().setItem(0, book);
        return true;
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
        for (int wall : new int[] {a.minX(), a.maxX() + 1}) {
            if (Math.abs(wall - x) > 9) continue;
            for (int v = Math.max(z - 7, a.minZ()); v <= Math.min(z + 7, a.maxZ() + 1); v += 2)
                p.spawnParticle(Particle.END_ROD, wall, y + .4, v, 1, 0, 0, 0, 0);
        }
        for (int wall : new int[] {a.minZ(), a.maxZ() + 1}) {
            if (Math.abs(wall - z) > 9) continue;
            for (int v = Math.max(x - 7, a.minX()); v <= Math.min(x + 7, a.maxX() + 1); v += 2)
                p.spawnParticle(Particle.END_ROD, v, y + .4, wall, 1, 0, 0, 0, 0);
        }
        if (s.portal.center(p.getWorld()).distanceSquared(l) < 256)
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
