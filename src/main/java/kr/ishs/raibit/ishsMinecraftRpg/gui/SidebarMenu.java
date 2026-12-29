package kr.ishs.raibit.ishsMinecraftRpg.gui;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.function.Consumer;

/**
 * 사이드바(화면 오른쪽)의 두 칸을 플레이어마다 펼치고 접는 버튼. 마인크래프트에서는 사이드바 자체를 누를 수 없어서,
 * 이동의 별 창과 /화면 창에 버튼을 둔다. 고른 상태는 플레이어에게 저장되어 다시 접속해도 그대로다.
 */
public final class SidebarMenu implements Listener, CommandExecutor {
    private static final NamespacedKey BUTTON = new NamespacedKey("ishsminecraftrpg", "sidebar_button");

    public enum Section {
        INFO(Material.NAME_TAG, false),
        QUESTS(Material.WRITABLE_BOOK, true);

        private final NamespacedKey key = new NamespacedKey("ishsminecraftrpg", "sidebar_" + name().toLowerCase(java.util.Locale.ROOT));
        private final Material material;
        private final boolean openAtFirst;

        Section(Material material, boolean openAtFirst) {
            this.material = material;
            this.openAtFirst = openAtFirst;
        }

        public boolean isOpen(Player p) {
            return p.getPersistentDataContainer().getOrDefault(key, PersistentDataType.BOOLEAN, openAtFirst);
        }

        private String title() {
            return this == INFO ? Messages.get("scoreboard.info-title") : Messages.get("scoreboard.quest-title");
        }

        /** 사이드바에 보이는 칸 제목. 펼쳤으면 ▼, 접었으면 ▶ */
        public String heading(Player p) {
            return isOpen(p) ? Messages.get("scoreboard.section-open", "title", title())
                    : Messages.get("scoreboard.section-closed", "title", title());
        }
    }

    private final Consumer<Player> refresh;

    public SidebarMenu(Consumer<Player> refresh) {
        this.refresh = refresh;
    }

    /** 두 버튼을 창의 {@code slot} 칸과 그 두 칸 오른쪽에 놓는다 */
    public static void addButtons(Inventory menu, Player p, int slot) {
        menu.setItem(slot, button(p, Section.INFO));
        menu.setItem(slot + 2, button(p, Section.QUESTS));
    }

    @SuppressWarnings("deprecation")
    private static ItemStack button(Player p, Section section) {
        ItemStack item = new ItemStack(section.material);
        item.editMeta(meta -> {
            meta.setMaxStackSize(1);
            meta.setDisplayName(section.heading(p));
            meta.setLore(List.of(section.isOpen(p) ? Messages.get("scoreboard.button-close") : Messages.get("scoreboard.button-open")));
            meta.getPersistentDataContainer().set(BUTTON, PersistentDataType.STRING, section.name());
        });
        return item;
    }

    private static Section sectionOf(ItemStack item) {
        if (item == null || item.isEmpty() || !item.hasItemMeta()) return null;
        String name = item.getItemMeta().getPersistentDataContainer().get(BUTTON, PersistentDataType.STRING);
        return name == null ? null : Section.valueOf(name);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Messages.send(sender, "common.players-only");
            return true;
        }
        Inventory menu = PluginGui.create(PluginGui.Type.SIDEBAR, 9, Messages.get("scoreboard.menu-title"));
        addButtons(menu, p, 3);
        p.openInventory(menu);
        return true;
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        boolean own = PluginGui.is(e, PluginGui.Type.SIDEBAR);
        if (own) e.setCancelled(true);
        if (!own && !PluginGui.is(e, PluginGui.Type.TRAVEL)) return;
        Inventory top = e.getView().getTopInventory();
        if (!top.equals(e.getClickedInventory()) || !e.getCursor().isEmpty() || e.getClick() == ClickType.DOUBLE_CLICK) return;
        Section section = sectionOf(e.getCurrentItem());
        if (section == null || !(e.getWhoClicked() instanceof Player p)) return;
        e.setCancelled(true);
        p.getPersistentDataContainer().set(section.key, PersistentDataType.BOOLEAN, !section.isOpen(p));
        top.setItem(e.getSlot(), button(p, section));
        refresh.accept(p);
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (PluginGui.is(e, PluginGui.Type.SIDEBAR)) e.setCancelled(true);
    }
}
