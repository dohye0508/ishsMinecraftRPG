package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Bukkit;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.PlayerInventory;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Keeps the {@link TravelStar} in its hotbar slot: it cannot be dropped, moved, put in a container, crafted
 * with or lost on death. {@link TravelStar#keep} puts back whatever is removed here.
 */
public final class StarGuard implements Listener {
    private final FestivalGame game;
    /** Players whose open window is cleared of stars on the next tick. */
    private final Set<UUID> queued = new HashSet<>();

    public StarGuard(FestivalGame game) {
        this.game = game;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drop(PlayerDropItemEvent e) {
        if (TravelStar.is(e.getItemDrop().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void click(InventoryClickEvent e) {
        if (!(e.getWhoClicked() instanceof Player p)) return;
        // The recipe book and trades can pull the star into their own slots: keep the result back and clear it.
        if (holdsStar(foreignTop(e.getView()))) {
            e.setCancelled(true);
            clearLater(p);
            return;
        }
        boolean star = TravelStar.is(e.getCurrentItem()) || TravelStar.is(e.getCursor());
        if (!star && e.getClick() == ClickType.NUMBER_KEY && e.getHotbarButton() >= 0)
            star = TravelStar.is(p.getInventory().getItem(e.getHotbarButton()));
        if (!star && e.getClick() == ClickType.SWAP_OFFHAND)
            star = TravelStar.is(p.getInventory().getItemInOffHand());
        if (star) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void drag(InventoryDragEvent e) {
        if (TravelStar.is(e.getOldCursor())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void craft(PrepareItemCraftEvent e) {
        if (!holdsStar(e.getInventory())) return;
        e.getInventory().setResult(null);
        for (HumanEntity viewer : e.getViewers()) if (viewer instanceof Player p) clearLater(p);
    }

    /** A star left in a crafting or trading slot would come back as a second one or fall to the ground. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void close(InventoryCloseEvent e) {
        if (e.getPlayer() instanceof Player) clear(foreignTop(e.getView()));
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void spawn(ItemSpawnEvent e) {
        if (TravelStar.is(e.getEntity().getItemStack())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void swapHands(PlayerSwapHandItemsEvent e) {
        if (TravelStar.is(e.getMainHandItem()) || TravelStar.is(e.getOffHandItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void armorStand(PlayerArmorStandManipulateEvent e) {
        if (TravelStar.is(e.getPlayerItem())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void death(PlayerDeathEvent e) {
        e.getDrops().removeIf(TravelStar::is);
    }

    /** The window's own slots, or null for another player's inventory, where the star belongs. */
    private static Inventory foreignTop(InventoryView view) {
        Inventory top = view.getTopInventory();
        return top instanceof PlayerInventory ? null : top;
    }

    private static boolean holdsStar(Inventory inv) {
        if (inv == null) return false;
        for (var item : inv.getContents()) if (TravelStar.is(item)) return true;
        return false;
    }

    private static void clear(Inventory inv) {
        if (inv == null) return;
        for (int slot = 0; slot < inv.getSize(); slot++)
            if (TravelStar.is(inv.getItem(slot))) inv.setItem(slot, null);
    }

    private void clearLater(Player p) {
        if (!queued.add(p.getUniqueId())) return;
        Bukkit.getScheduler().runTask(game.plugin, () -> {
            queued.remove(p.getUniqueId());
            if (!p.isOnline()) return;
            clear(foreignTop(p.getOpenInventory()));
            if (TravelStar.is(p.getItemOnCursor())) p.setItemOnCursor(null);
        });
    }
}
