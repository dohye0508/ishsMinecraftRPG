package kr.ishs.raibit.ishsMinecraftRpg.gui;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryAction;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;

/**
 * 아이콘을 내 보관함(아래쪽 칸)으로 옮겨야 선택되는 GUI (동아리 선택, 이동의 별).
 * 아이콘을 집거나 창 안에서 자리를 바꾸는 것만으로는 선택되지 않는다. 아이콘은 실제로 보관함에 들어가지 않는다.
 */
public final class MenuPick implements Listener {
    private static final NamespacedKey KEY = new NamespacedKey("ishsminecraftrpg", "menu_choice");

    enum Result { ALLOW, DENY, PICK_CURRENT, PICK_CURSOR }

    /** 이 아이콘을 고르면 나올 값을 적어 둔다 */
    public static ItemStack tag(ItemStack icon, String choice) {
        icon.editMeta(meta -> {
            meta.setMaxStackSize(1);
            meta.getPersistentDataContainer().set(KEY, PersistentDataType.STRING, choice);
        });
        return icon;
    }

    private static String choice(ItemStack item) {
        return item == null || item.isEmpty() || !item.hasItemMeta()
                ? null
                : item.getItemMeta().getPersistentDataContainer().get(KEY, PersistentDataType.STRING);
    }

    /** 클릭을 처리하고, 아이콘을 보관함으로 옮긴 클릭이면 고른 값을, 아니면 null 을 돌려준다 */
    public static String handle(InventoryClickEvent e) {
        String current = choice(e.getCurrentItem());
        String cursor = choice(e.getCursor());
        boolean top = e.getClickedInventory() != null
                && e.getClickedInventory().equals(e.getView().getTopInventory());
        Result result = decide(e.getAction(), top, current != null, cursor != null);
        if (result != Result.ALLOW) e.setCancelled(true);
        return switch (result) {
            case PICK_CURRENT -> current;
            case PICK_CURSOR -> cursor;
            default -> null;
        };
    }

    static Result decide(InventoryAction action, boolean top, boolean currentIcon, boolean cursorIcon) {
        return switch (action) {
            case PICKUP_ALL, PICKUP_HALF, PICKUP_SOME, PICKUP_ONE ->
                    top && currentIcon && !cursorIcon ? Result.ALLOW : Result.DENY;
            case PLACE_ALL, PLACE_SOME, PLACE_ONE, SWAP_WITH_CURSOR ->
                    !cursorIcon ? Result.DENY : top ? Result.ALLOW : Result.PICK_CURSOR;
            case MOVE_TO_OTHER_INVENTORY -> top && currentIcon ? Result.PICK_CURRENT : Result.DENY;
            default -> Result.DENY; // 버리기, 숫자키, 왼손 바꾸기, 더블클릭, 복제
        };
    }

    private static boolean isMenu(Inventory top) {
        return PluginGui.is(top, PluginGui.Type.CLUB) || PluginGui.is(top, PluginGui.Type.TRAVEL);
    }

    /** 손(커서)에 든 아이콘을 지운다. 창이 닫힐 때 보관함으로 들어가지 않게 한다 */
    public static void clearCursor(Player p) {
        if (choice(p.getItemOnCursor()) != null) p.setItemOnCursor(null);
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (isMenu(e.getView().getTopInventory())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void close(InventoryCloseEvent e) {
        if (isMenu(e.getInventory()) && e.getPlayer() instanceof Player p) clearCursor(p);
    }

    /** 서버가 갑자기 꺼져 아이콘이 남았더라도 다음 접속 때 치운다 */
    @EventHandler
    public void join(PlayerJoinEvent e) {
        Inventory inv = e.getPlayer().getInventory();
        for (int slot = 0; slot < inv.getSize(); slot++)
            if (choice(inv.getItem(slot)) != null) inv.setItem(slot, null);
    }
}
