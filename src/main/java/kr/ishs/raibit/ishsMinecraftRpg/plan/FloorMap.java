package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.pack.PackServer;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 학교 지도(/지도): 학교 안에 있는 동안 내 위치가 찍힌 지도를 보여 준다. 무엇을 그릴지는 {@link FloorPlans}.
 *
 * <p>자바 플레이어에게는 화면에 고정해서 띄우고({@link FloorScreen}), 그럴 수 없는 사람에게는 빈 왼손에 지도를 쥐여 준다.
 * 지도 아이템은 왼손에만 있을 수 있다. 다른 물건을 왼손에 들면 지도가 비켜 주고, 떨어뜨리거나 상자·액자에 넣을 수 없다.
 */
public final class FloorMap implements Listener, CommandExecutor, TabCompleter {

    private static final long CHECK_TICKS = 5L, SCREEN_TICKS = 2L;
    private static final int OFF_HAND = 40;

    private final IshsMinecraftRpg plugin;
    private final FloorScreen screen;
    private final NamespacedKey mark, on, size, hinted, screenHinted, pool;
    /** 지금 지도를 들고 있는 사람과 그 사람의 지도 */
    private final Map<UUID, MapView> showing = new HashMap<>();
    /** 쓰지 않는 지도. 지도는 만들 때마다 월드에 파일로 남으므로 번호를 월드에 적어 두고 서버를 껐다 켜도 다시 쓴다 */
    private final Deque<MapView> free = new ArrayDeque<>();
    private boolean poolLoaded;

    public FloorMap(IshsMinecraftRpg plugin, PackServer server) {
        this.plugin = plugin;
        screen = new FloorScreen(plugin, server);
        mark = new NamespacedKey(plugin, "floor_map");
        on = new NamespacedKey(plugin, "floor_map_on");
        size = new NamespacedKey(plugin, "floor_map_size");
        hinted = new NamespacedKey(plugin, "floor_map_hinted");
        screenHinted = new NamespacedKey(plugin, "floor_map_screen_hinted");
        pool = new NamespacedKey(plugin, "floor_map_ids");
    }

    public void start() {
        reload();
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (screen.ready(p)) updateScreen(p);
        }, SCREEN_TICKS, SCREEN_TICKS);
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) update(p);
        }, CHECK_TICKS, CHECK_TICKS);
    }

    /** 설정을 다시 읽은 뒤: 화면 지도의 리소스팩을 새로 만들고, 바뀌었으면 다시 보낸다 */
    public void reload() {
        if (!screen.reload()) return;
        for (Player p : Bukkit.getOnlinePlayers()) if (isOn(p)) screen.offer(p);
    }

    /** 서버가 꺼질 때 모두의 지도를 거둔다 (플레이어 저장 파일에 남지 않게) */
    public void shutdown() {
        screen.shutdown();
        for (Player p : Bukkit.getOnlinePlayers()) take(p);
    }

    private boolean isOn(Player p) {
        return p.getPersistentDataContainer().getOrDefault(on, PersistentDataType.BOOLEAN, FloorPlans.defaultOn());
    }

    private boolean wants(Player p) {
        return !p.isDead() && p.getGameMode() != GameMode.SPECTATOR && isOn(p)
                && plugin.getAuthManager().isAuthenticated(p) && FloorPlans.at(p.getLocation()) != null;
    }

    private ScreenPack.Size sizeOf(Player p) {
        ScreenPack.Size chosen = ScreenPack.Size.of(p.getPersistentDataContainer().getOrDefault(size, PersistentDataType.STRING, ""));
        return chosen == null ? ScreenPack.Size.LARGE : chosen;
    }

    private void updateScreen(Player p) {
        FloorPlans.Plan plan = wants(p) ? FloorPlans.at(p.getLocation()) : null;
        if (plan == null) {
            screen.hide(p);
            return;
        }
        screen.show(p, plan, sizeOf(p));
        hint(p, screenHinted, "floor-map.hint-screen");
    }

    private void update(Player p) {
        PlayerInventory inv = p.getInventory();
        removeStrays(p, inv);
        if (!wants(p) || screen.handles(p)) {
            take(p);
            return;
        }
        ItemStack held = inv.getItemInOffHand();
        if (isMap(held) && showing.containsKey(p.getUniqueId())) return;
        if (!held.isEmpty() && !isMap(held)) {
            release(p); // 다른 물건을 들었다
            return;
        }
        inv.setItemInOffHand(item(showing.computeIfAbsent(p.getUniqueId(), id -> borrow())));
        hint(p, hinted, "floor-map.hint");
    }

    /** 왼손이 아닌 곳에 있는 지도를 지운다 (크리에이티브에서 옮긴 것 등) */
    private void removeStrays(Player p, PlayerInventory inv) {
        if (isMap(p.getItemOnCursor())) p.setItemOnCursor(null);
        if (!inv.contains(Material.FILLED_MAP)) return;
        for (int i = 0; i < inv.getSize(); i++) if (i != OFF_HAND && isMap(inv.getItem(i))) inv.setItem(i, null);
    }

    private void take(Player p) {
        if (isMap(p.getInventory().getItemInOffHand())) p.getInventory().setItemInOffHand(null);
        release(p);
    }

    private void release(Player p) {
        MapView view = showing.remove(p.getUniqueId());
        if (view != null) free.push(view);
    }

    /** 처음 한 번만 알려 준다 */
    private void hint(Player p, NamespacedKey told, String message) {
        PersistentDataContainer data = p.getPersistentDataContainer();
        if (data.has(told)) return;
        data.set(told, PersistentDataType.BOOLEAN, true);
        Messages.send(p, message);
    }

    // ===== 지도 아이템 =====

    private boolean isMap(ItemStack item) {
        return item != null && item.getType() == Material.FILLED_MAP && item.hasItemMeta()
                && item.getItemMeta().getPersistentDataContainer().has(mark);
    }

    @SuppressWarnings("deprecation")
    private ItemStack item(MapView view) {
        ItemStack item = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) item.getItemMeta();
        meta.setMapView(view);
        meta.setDisplayName(Messages.get("floor-map.item-name"));
        meta.setLore(Messages.list("floor-map.item-lore"));
        meta.getPersistentDataContainer().set(mark, PersistentDataType.BOOLEAN, true);
        item.setItemMeta(meta);
        return item;
    }

    private MapView borrow() {
        World world = FestivalGame.mainWorld();
        PersistentDataContainer data = world.getPersistentDataContainer();
        if (!poolLoaded) {
            poolLoaded = true;
            for (int id : data.getOrDefault(pool, PersistentDataType.INTEGER_ARRAY, new int[0])) {
                MapView old = mapById(id);
                if (old != null) free.add(prepare(old));
            }
        }
        if (!free.isEmpty()) return free.pop();
        MapView made = prepare(Bukkit.createMap(world));
        int[] ids = data.getOrDefault(pool, PersistentDataType.INTEGER_ARRAY, new int[0]);
        ids = Arrays.copyOf(ids, ids.length + 1);
        ids[ids.length - 1] = made.getId();
        data.set(pool, PersistentDataType.INTEGER_ARRAY, ids);
        return made;
    }

    @SuppressWarnings("deprecation") // 번호로 지도를 찾는 다른 방법이 없다
    private static MapView mapById(int id) {
        return Bukkit.getMap(id);
    }

    private static MapView prepare(MapView view) {
        for (MapRenderer r : new ArrayList<>(view.getRenderers())) view.removeRenderer(r);
        view.addRenderer(new FloorMapRenderer());
        view.setTrackingPosition(false); // 다른 플레이어를 표시하지 않는다
        view.setUnlimitedTracking(false);
        view.setLocked(true);            // 주변 지형을 그리느라 서버가 일하지 않게 한다
        return view;
    }

    // ===== 지도가 왼손을 벗어나지 않게 =====

    /** F: 오른손에 든 것이 있으면 지도가 비켜 주고, 빈손이면 아무 일도 없다 */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSwap(PlayerSwapHandItemsEvent event) {
        if (!isMap(event.getMainHandItem())) return;
        ItemStack toOffHand = event.getOffHandItem();
        if (toOffHand == null || toOffHand.isEmpty()) event.setCancelled(true);
        else event.setMainHandItem(null);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p) || event.getClick() == ClickType.CREATIVE) return;
        PlayerInventory inv = p.getInventory();
        if (isMap(event.getCurrentItem())) {
            ItemStack cursor = event.getCursor();
            boolean put = switch (event.getClick()) {
                case LEFT, RIGHT -> cursor != null && !cursor.isEmpty();
                case NUMBER_KEY -> {
                    ItemStack hot = event.getHotbarButton() < 0 ? null : inv.getItem(event.getHotbarButton());
                    yield hot != null && !hot.isEmpty();
                }
                default -> false;
            };
            if (put) event.setCurrentItem(null); // 그 칸에 놓으려는 물건에 자리를 비켜 준다
            else event.setCancelled(true);
        } else if (event.getClick() == ClickType.SWAP_OFFHAND && isMap(inv.getItemInOffHand())) {
            ItemStack current = event.getCurrentItem();
            if (current == null || current.isEmpty()) event.setCancelled(true);
            else inv.setItemInOffHand(null);
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onDrag(InventoryDragEvent event) {
        if (isMap(event.getOldCursor())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND && isMap(event.getItem())) event.setCancelled(true);
    }

    /** 액자나 갑옷 거치대에 넣기 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (event.getHand() == EquipmentSlot.OFF_HAND && isMap(event.getPlayer().getInventory().getItemInOffHand())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        onInteractEntity(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (isMap(event.getPlayerItem())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(this::isMap);
        take(event.getEntity());
    }

    /** 어떤 경로로든 바닥에 떨어지려 하면 없앤다 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (isMap(event.getEntity().getItemStack())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        take(event.getPlayer());
        screen.forget(event.getPlayer());
    }

    // ===== 화면 지도의 리소스팩 =====

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (isOn(event.getPlayer())) screen.offer(event.getPlayer());
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent event) {
        screen.onStatus(event);
    }

    // ===== /지도 =====

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Messages.send(sender, "common.players-only");
            return true;
        }
        PersistentDataContainer data = p.getPersistentDataContainer();
        ScreenPack.Size chosen = args.length == 0 ? null : ScreenPack.Size.of(args[0]);
        boolean next = chosen != null || (args.length == 0 ? !isOn(p) : switch (args[0]) {
            case "켜기", "on" -> true;
            case "끄기", "off" -> false;
            default -> !isOn(p);
        });
        data.set(on, PersistentDataType.BOOLEAN, next);
        if (chosen != null) data.set(size, PersistentDataType.STRING, chosen.label);
        if (next) screen.offer(p);
        boolean fixed = screen.handles(p);
        data.set(fixed ? screenHinted : hinted, PersistentDataType.BOOLEAN, true);
        update(p);
        if (screen.ready(p)) updateScreen(p);
        if (!next) Messages.send(p, "floor-map.turned-off");
        else if (fixed && chosen != null) Messages.send(p, "floor-map.resized", "size", chosen.label);
        else Messages.send(p, fixed ? "floor-map.turned-on-screen" : "floor-map.turned-on");
        if (next && !fixed && wants(p) && !showing.containsKey(p.getUniqueId())) Messages.send(p, "floor-map.hand-full");
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        return args.length == 1 ? List.of("켜기", "끄기", "크게", "보통", "작게").stream().filter(s -> s.startsWith(args[0])).toList() : List.of();
    }
}
