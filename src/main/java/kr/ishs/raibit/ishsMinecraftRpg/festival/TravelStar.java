package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.gui.MenuPick;
import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import kr.ishs.raibit.ishsMinecraftRpg.player.ClubGUI;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;

import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Allay;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataType;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The nether star in the last hotbar slot of everyone who plays the round. Right-clicking it opens
 * the travel menu. {@link StarGuard} keeps it in place.
 */
public final class TravelStar implements Listener {
    private static final NamespacedKey KEY = new NamespacedKey("ishsminecraftrpg", "travel_star");
    /** Club skills no longer exist, but inventories saved before may still hold their items. */
    private static final NamespacedKey OLD_SKILL = new NamespacedKey("ishsminecraftrpg", "skill");
    private static final int SLOT = 8;
    private static final Map<Integer, FestivalGame.Trip> MENU =
            Map.of(2, FestivalGame.Trip.WILD, 4, FestivalGame.Trip.BASE, 6, FestivalGame.Trip.SCHOOL);

    private static final int CLUB_SLOT = 8;
    private static final String CLUB = "CLUB";

    private final FestivalGame game;
    private final Set<UUID> cleanedOldSkills = new HashSet<>();

    public TravelStar(FestivalGame game) {
        this.game = game;
    }

    public static boolean is(ItemStack item) {
        return item != null
                && item.getType() == Material.NETHER_STAR
                && item.getPersistentDataContainer().has(KEY);
    }

    static boolean isOldSkill(ItemStack item) {
        return item != null
                && !item.getType().isAir()
                && item.getPersistentDataContainer().has(OLD_SKILL);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent e) {
        cleanedOldSkills.remove(e.getPlayer().getUniqueId());
    }

    /** Gives the star to a player of the round and takes it from everyone else. Takes old skill items from all once per session. */
    public void keep(Player p) {
        PlayerInventory inv = p.getInventory();
        boolean playing = game.playing(p) && !p.isDead();
        boolean scanOld = cleanedOldSkills.add(p.getUniqueId());
        if (scanOld) {
            for (int slot = 0; slot < inv.getSize(); slot++) {
                ItemStack item = inv.getItem(slot);
                if (((slot != SLOT || !playing) && is(item)) || isOldSkill(item)) inv.setItem(slot, null);
            }
        } else if (inv.contains(Material.NETHER_STAR)) {
            for (int slot = 0; slot < inv.getSize(); slot++) {
                ItemStack item = inv.getItem(slot);
                if ((slot != SLOT || !playing) && is(item)) inv.setItem(slot, null);
            }
        }
        if (!playing) return;
        ItemStack held = inv.getItem(SLOT);
        if (is(held)) return;
        if (held != null && !held.isEmpty()) {
            // Anything else in this slot moves over once there is room.
            int free = inv.firstEmpty();
            if (free < 0) return;
            inv.setItem(free, held);
        }
        ItemStack star = icon(Material.NETHER_STAR, "이동의 별", NamedTextColor.AQUA, "우클릭하면 갈 곳을 고릅니다.");
        star.editMeta(meta -> {
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.BYTE, (byte) 1);
        });
        inv.setItem(SLOT, star);
    }

    private static ItemStack icon(Material material, String name, NamedTextColor color, String line) {
        ItemStack item = new ItemStack(material);
        item.editMeta(meta -> {
            meta.displayName(Component.text(name, color).decoration(TextDecoration.ITALIC, false));
            meta.lore(List.of(
                    Component.text(line, NamedTextColor.GRAY).decoration(TextDecoration.ITALIC, false)));
        });
        return item;
    }

    private void open(Player p) {
        if (!game.playing(p)) return;
        Inventory menu = PluginGui.create(PluginGui.Type.TRAVEL, 9, "갈 곳을 내 보관함으로 옮기세요");
        MENU.forEach((slot, trip) -> menu.setItem(slot, MenuPick.tag(switch (trip) {
            case WILD -> icon(Material.IRON_PICKAXE, "백운산", NamedTextColor.GREEN, "자원 채집, 몬스터 사냥");
            case BASE -> game.destination(p, trip) == null
                    ? icon(Material.BARRIER, "동아리 거점", NamedTextColor.RED, "거점이 함락되어 갈 수 없습니다.")
                    : icon(Material.BEACON, "동아리 거점", NamedTextColor.GOLD, "우리 동아리의 섬");
            case SCHOOL -> icon(Material.BOOKSHELF, "학교", NamedTextColor.AQUA, "본관 앞");
        }, trip.name())));
        menu.setItem(CLUB_SLOT, MenuPick.tag(
                icon(Material.WHITE_BANNER, "동아리 바꾸기", NamedTextColor.YELLOW, "다른 동아리로 옮깁니다."), CLUB));
        p.openInventory(menu);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void use(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick() || !is(e.getItem())) return;
        // FestivalRules cancels clicks on the portal and the beacons, which denies the item too. The block
        // alone is also denied when the click went through the air and Paper found a block behind it.
        boolean handled = e.useItemInHand() == Event.Result.DENY;
        e.setCancelled(true);
        if (e.getHand() == EquipmentSlot.HAND && !handled) open(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOW)
    public void give(PlayerInteractEntityEvent e) {
        if ((e.getRightClicked() instanceof ItemFrame || e.getRightClicked() instanceof Allay)
                && is(e.getPlayer().getInventory().getItem(e.getHand()))) e.setCancelled(true);
    }

    @EventHandler
    public void choose(InventoryClickEvent e) {
        if (!PluginGui.is(e, PluginGui.Type.TRAVEL)) return;
        // Lifting or swapping icons goes nowhere; moving one to the own inventory does.
        String choice = MenuPick.handle(e);
        if (choice == null) return;
        Player p = (Player) e.getWhoClicked();
        if (choice.equals(CLUB)) {
            Bukkit.getScheduler().runTask(game.plugin, () -> {
                if (!PluginGui.hasOpen(p, PluginGui.Type.TRAVEL)) return;
                p.closeInventory();
                // Bedrock drops a window that opens while the last one is still closing.
                Bukkit.getScheduler().runTaskLater(game.plugin, () -> {
                    if (p.isOnline()) ClubGUI.openClubGUI(p);
                }, 10L);
            });
            return;
        }
        FestivalGame.Trip trip = FestivalGame.Trip.valueOf(choice);
        Bukkit.getScheduler().runTask(game.plugin, () -> {
            if (!PluginGui.hasOpen(p, PluginGui.Type.TRAVEL)) return;
            p.closeInventory();
            game.travel(p, trip);
        });
    }
}
