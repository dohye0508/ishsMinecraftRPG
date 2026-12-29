package kr.ishs.raibit.ishsMinecraftRpg.plan;

import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthManager;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.Sound;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Display;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.player.PlayerToggleSneakEvent;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;

/**
 * 그림 안내: 처음 로그인한 사람을 하늘에 떠 있는 닫힌 방으로 보내 그림(plans.yml 의 guide)을 한 장씩 보여 주고,
 * 다 보면 원래 자리로 돌려보낸다. 리소스팩 없이 지도 액자로 그리므로 자바와 베드락에서 똑같이 보인다.
 *
 * <p>쪽마다 액자 한 벌이 같은 벽에 겹쳐 걸려 있고, 사람마다 자기가 보는 쪽의 액자만 보인다. 그래서 여러 명이 같은
 * 자리에서 서로 다른 쪽을 볼 수 있고, 누가 넘겨도 다른 사람에게 그림을 다시 보내지 않는다.
 */
public final class PictureGuide implements Listener, CommandExecutor {

    /** 이보다 빨리 이어진 신호는 한 번 누른 것으로 본다 (한 번에 두 신호를 보내는 기기, 꾹 누르고 있기) */
    private static final long PRESS_GAP_MILLIS = 250;
    private static final long CLUB_DELAY_TICKS = 20;
    /** 벽 말고 방에 쓰는 블록. 방을 치울 때는 이것과 벽 블록만 걷어 낸다 */
    private static final Set<Material> FITTINGS = Set.of(Material.BARRIER, Material.BLACK_CARPET, Material.LIGHT);

    private final IshsMinecraftRpg plugin;
    /** seen 끝까지 본 사람, back 방에 들어오기 전에 있던 곳 (방에 있는 동안에만 남아 있다) */
    private final NamespacedKey seen, back;
    private final NamespacedKey mapIds, placedBlocks, placedType;

    private GuideBooth booth;
    private List<byte[]> pictures = List.of();
    private final List<int[]> tickets = new ArrayList<>();
    private final List<List<ItemFrame>> frames = new ArrayList<>();
    private final List<Entity> fixtures = new ArrayList<>();
    private Entity previous;
    private BukkitTask building, reminding;

    /** 안내를 보고 있는 사람과 보고 있는 쪽 (0부터) */
    private final Map<UUID, Integer> viewing = new HashMap<>();
    private final Map<UUID, Long> pressed = new HashMap<>();

    public PictureGuide(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
        seen = new NamespacedKey(plugin, "picture_guide_seen");
        back = new NamespacedKey(plugin, "picture_guide_back");
        mapIds = new NamespacedKey(plugin, "picture_guide_ids");
        placedBlocks = new NamespacedKey(plugin, "picture_guide_blocks");
        placedType = new NamespacedKey(plugin, "picture_guide_block_type");
    }

    // ===== 방 =====

    /** 설정을 읽어 방을 다시 만든다. 잘못 적었으면 알리고 안내 없이 지낸다 */
    public void refresh(ConfigurationSection config, FloorPlans.Files files) {
        clear();
        booth = null;
        pictures = List.of();
        try {
            if (config == null) throw new IllegalArgumentException("guide 설정이 없습니다");
            GuideBooth next = GuideBooth.read(config);
            if (next != null) {
                List<byte[]> read = new ArrayList<>();
                for (String page : next.pages()) read.add(dither(WorldBoard.open(files, "plans/" + page + ".png", next.wall())));
                pictures = read;
                booth = next;
            }
        } catch (IOException | IllegalArgumentException e) {
            off(e.getMessage());
        }
        if (building != null) building.cancel();
        building = Bukkit.getScheduler().runTask(plugin, this::build);
        if (reminding == null) reminding = Bukkit.getScheduler().runTaskTimer(plugin, this::remind, 20L, 20L);
    }

    private void off(String reason) {
        booth = null;
        plugin.getLogger().warning("[plans.yml] 그림 안내를 띄우지 않습니다: " + reason);
    }

    /** 서버가 꺼질 때. 방에 있던 사람은 돌아갈 곳이 저장되어 있어 다음 접속 때 이어진다 */
    public void shutdown() {
        clear();
    }

    private void clear() {
        for (List<ItemFrame> page : frames) for (ItemFrame f : page) f.remove();
        for (Entity e : fixtures) e.remove();
        frames.clear();
        fixtures.clear();
        World world = FestivalGame.mainWorld();
        if (world != null) for (int[] at : tickets) world.removePluginChunkTicket(at[0], at[1], plugin);
        tickets.clear();
    }

    private void build() {
        World world = FestivalGame.mainWorld();
        if (world == null) return;
        place(world);
        if (booth != null) furnish(world);
        // /설정리로드 때 보고 있던 사람
        for (UUID id : List.copyOf(viewing.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p == null) continue;
            if (booth == null) p.teleport(home(p));
            else if (p.teleport(stand())) show(p, 0);
        }
    }

    /** 방의 블록을 빈자리에만 놓고, 놓은 자리를 월드에 적어 둔다. 옮기거나 끄면 적어 둔 블록만 걷어 낸다 */
    private void place(World world) {
        Map<GuideBooth.Cell, Material> blocks = booth == null ? Map.of() : booth.blocks();
        PersistentDataContainer data = world.getPersistentDataContainer();
        int[] old = data.getOrDefault(placedBlocks, PersistentDataType.INTEGER_ARRAY, new int[0]);
        Material oldType = Material.matchMaterial(data.getOrDefault(placedType, PersistentDataType.STRING, "BARRIER"));
        Set<GuideBooth.Cell> ours = new HashSet<>();
        for (int i = 0; i + 2 < old.length; i += 3) {
            Material now = world.getBlockAt(old[i], old[i + 1], old[i + 2]).getType();
            if (now == oldType || FITTINGS.contains(now)) ours.add(new GuideBooth.Cell(old[i], old[i + 1], old[i + 2]));
        }
        String obstacle = booth == null ? null : obstacle(world, blocks, ours);
        if (obstacle != null) {
            off(obstacle);
            blocks = Map.of();
        }
        for (GuideBooth.Cell at : ours) {
            if (!blocks.containsKey(at)) world.getBlockAt(at.x(), at.y(), at.z()).setType(Material.AIR, false);
        }
        int[] now = new int[blocks.size() * 3];
        int count = 0;
        for (var entry : blocks.entrySet()) {
            GuideBooth.Cell at = entry.getKey();
            Block b = world.getBlockAt(at.x(), at.y(), at.z());
            if (b.getType() != entry.getValue()) b.setType(entry.getValue(), false);
            now[count++] = at.x();
            now[count++] = at.y();
            now[count++] = at.z();
        }
        data.set(placedBlocks, PersistentDataType.INTEGER_ARRAY, now);
        if (booth != null) data.set(placedType, PersistentDataType.STRING, booth.wall().block().name());
    }

    /** @return 방을 세울 수 없는 까닭. 세울 수 있으면 null */
    private String obstacle(World world, Map<GuideBooth.Cell, Material> blocks, Set<GuideBooth.Cell> ours) {
        int[] room = booth.bounds();
        if (room[1] < world.getMinHeight() || room[4] >= world.getMaxHeight()) return "guide.corner 의 Y 가 월드 높이를 벗어납니다";
        for (int x = room[0]; x <= room[3]; x++) for (int y = room[1]; y <= room[4]; y++) for (int z = room[2]; z <= room[5]; z++) {
            Block b = world.getBlockAt(x, y, z);
            GuideBooth.Cell at = new GuideBooth.Cell(x, y, z);
            if (!b.isEmpty() && !ours.contains(at) && b.getType() != blocks.get(at)) {
                return "guide 자리에 다른 블록이 있습니다: " + x + " " + y + " " + z;
            }
        }
        return null;
    }

    private void furnish(World world) {
        int[] room = booth.bounds();
        for (int cx = room[0] >> 4; cx <= room[3] >> 4; cx++) for (int cz = room[2] >> 4; cz <= room[5] >> 4; cz++) {
            world.addPluginChunkTicket(cx, cz, plugin); // 사람이 없어도 액자가 사라지지 않게
            tickets.add(new int[]{cx, cz});
        }
        MapView[] maps = WorldBoard.maps(world, mapIds, pictures, booth.wall());
        int each = maps.length / pictures.size();
        for (int page = 0; page < pictures.size(); page++) {
            List<ItemFrame> hung = new ArrayList<>();
            for (int i = 0; i < each; i++) hung.add(WorldBoard.hang(world, booth.wall(), i, maps[page * each + i], false));
            frames.add(hung);
        }
        previous = plate(world, false);
        plate(world, true);
        label(world, false, Messages.get("picture-guide.previous"));
        label(world, true, Messages.get("picture-guide.next"));
    }

    private Entity plate(World world, boolean next) {
        Entity plate = world.spawn(at(world, booth.press(next)), Interaction.class, e -> {
            e.setPersistent(false);
            e.setInteractionWidth(GuideBooth.PRESS_WIDTH);
            e.setInteractionHeight(GuideBooth.PRESS_HEIGHT);
            e.setResponsive(true);
        });
        fixtures.add(plate);
        return plate;
    }

    private void label(World world, boolean next, String text) {
        fixtures.add(world.spawn(at(world, booth.label(next)), TextDisplay.class, e -> {
            e.setPersistent(false);
            e.text(AuthManager.legacy(text));
            e.setBillboard(Display.Billboard.CENTER);
            e.setBrightness(new Display.Brightness(15, 15));
            e.setDefaultBackground(false);
            e.setBackgroundColor(Color.fromARGB(0));
            e.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(1.8f), new AxisAngle4f()));
        }));
    }

    private static Location at(World world, double[] point) {
        return new Location(world, point[0], point[1], point[2]);
    }

    private Location stand() {
        Location at = at(FestivalGame.mainWorld(), booth.from(0, 0, 0));
        at.setYaw(booth.yaw());
        return at;
    }

    private boolean inside(Location at) {
        return booth != null && FestivalGame.isMain(at.getWorld()) && booth.contains(at.getX(), at.getY(), at.getZ());
    }

    /**
     * 그림을 지도 색 번호로 바꾼다. 지도에는 색이 244가지뿐이라 가장 가까운 색만 고르면 하늘처럼 서서히 변하는 곳에
     * 띠가 생기고 색이 튄다. 모자란 만큼을 옆 점들로 넘겨(플로이드-스타인버그) 섞여 보이게 한다.
     */
    @SuppressWarnings({"deprecation", "removal"}) // 색 번호로 바로 그려야 빠르다
    static byte[] dither(BufferedImage image) {
        int w = image.getWidth(), h = image.getHeight();
        byte[] out = new byte[w * h];
        byte[] nearest = new byte[1 << 18]; // 빨강, 초록, 파랑 6비트씩. 0 은 아직 찾지 않은 색
        int[] shown = new int[256];
        float[][] here = new float[3][w + 2], below = new float[3][w + 2]; // 옆 점에서 넘어온 몫. 양끝에 한 칸씩 남긴다
        float[] want = new float[3];
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = image.getRGB(x, y), key = 0;
                for (int c = 0; c < 3; c++) {
                    want[c] = Math.max(0, Math.min(255, (rgb >> (16 - 8 * c) & 255) + here[c][x + 1]));
                    key = key << 6 | (int) want[c] >> 2;
                }
                byte color = nearest[key];
                if (color == 0) {
                    color = nearest[key] = MapPalette.matchColor(new java.awt.Color(
                            Math.round(want[0]), Math.round(want[1]), Math.round(want[2])));
                    shown[color & 255] = MapPalette.getColor(color).getRGB();
                }
                out[y * w + x] = color;
                for (int c = 0; c < 3; c++) {
                    float miss = want[c] - (shown[color & 255] >> (16 - 8 * c) & 255);
                    here[c][x + 2] += miss * 7 / 16;
                    below[c][x] += miss * 3 / 16;
                    below[c][x + 1] += miss * 5 / 16;
                    below[c][x + 2] += miss / 16;
                }
            }
            float[][] done = here;
            here = below;
            below = done;
            for (float[] row : below) Arrays.fill(row, 0);
        }
        return out;
    }

    // ===== 보여 주기 =====

    /** 지금 안내방에서 그림을 보고 있는지 */
    public boolean showing(Player p) {
        return viewing.containsKey(p.getUniqueId());
    }

    /** 로그인하고 제자리로 돌아온 뒤. 아직 안내를 다 보지 않은 사람에게 보여 주고, 아니면 바로 동아리 선택으로 넘어간다 */
    public void afterLogin(Player player) {
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (!player.isOnline() || showing(player)) return;
            PersistentDataContainer data = player.getPersistentDataContainer();
            boolean leftInside = data.has(back); // 안내 도중에 나갔다
            boolean show = !data.has(seen) && (leftInside || !plugin.festival().travelLocked(player));
            if (show && begin(player)) return;
            if (leftInside || inside(player.getLocation())) {
                player.teleport(home(player));
                data.remove(back);
            }
            offerClub(player);
        });
    }

    private void offerClub(Player player) {
        // 텔레포트 이후 인벤토리 여는 것이 안정적 (1초)
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (!showing(player)) plugin.getAuthManager().offerClub(player);
        }, CLUB_DELAY_TICKS);
    }

    private boolean begin(Player p) {
        // 관전자는 누를 수 없어 넘기지 못한다
        if (booth == null || frames.isEmpty() || p.isDead() || p.getGameMode() == GameMode.SPECTATOR) return false;
        repair();
        p.closeInventory();
        p.leaveVehicle();
        PersistentDataContainer data = p.getPersistentDataContainer();
        // 안내 도중에 나갔다 온 사람은 처음에 적어 둔 곳을 그대로 쓴다
        boolean firstTime = !data.has(back);
        if (firstTime) data.set(back, PersistentDataType.STRING, spot(p.getLocation()));
        if (!p.teleport(stand())) {
            if (firstTime) data.remove(back);
            return false;
        }
        for (UUID id : viewing.keySet()) {
            Player other = Bukkit.getPlayer(id);
            if (other == null) continue;
            other.hidePlayer(plugin, p); // 모두 같은 자리에 서므로 서로 앞을 가린다
            p.hidePlayer(plugin, other);
        }
        show(p, 0);
        return true;
    }

    /** 관리자 명령 등으로 액자나 누르는 판이 지워졌으면 다시 단다 */
    private void repair() {
        if (Stream.concat(fixtures.stream(), frames.stream().flatMap(List::stream)).allMatch(Entity::isValid)) return;
        clear();
        furnish(FestivalGame.mainWorld());
        for (var entry : Map.copyOf(viewing).entrySet()) {
            Player other = Bukkit.getPlayer(entry.getKey());
            if (other != null) show(other, entry.getValue());
        }
    }

    private void show(Player p, int page) {
        for (int i = 0; i < frames.size(); i++) if (i != page) for (ItemFrame f : frames.get(i)) p.hideEntity(plugin, f);
        for (ItemFrame f : frames.get(page)) p.showEntity(plugin, f);
        viewing.put(p.getUniqueId(), page);
        remind(p, page);
    }

    private void remind(Player p, int page) {
        int total = frames.size();
        plugin.getStatManager().notice(p, page + 1 < total
                ? Messages.get("picture-guide.page", "page", page + 1, "total", total)
                : Messages.get("picture-guide.last-page", "page", page + 1, "total", total));
    }

    /** 아이템 칸 위의 안내는 저절로 사라지므로 보는 동안 계속 띄운다 */
    private void remind() {
        if (frames.isEmpty()) return;
        for (var entry : viewing.entrySet()) {
            Player p = Bukkit.getPlayer(entry.getKey());
            if (p != null) remind(p, entry.getValue());
        }
    }

    private void press(Player p, int step) {
        long now = System.currentTimeMillis();
        Long last = pressed.put(p.getUniqueId(), now);
        if (last != null && now - last < PRESS_GAP_MILLIS) return;
        Integer page = viewing.get(p.getUniqueId());
        if (page == null || frames.isEmpty()) return;
        int next = GuideBooth.turned(page, step, frames.size());
        if (next == page) return;
        if (next == frames.size()) {
            finish(p);
            return;
        }
        show(p, next);
        p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 1f, 1f);
    }

    /** 다 봤거나 /안내 로 닫았다. 방을 나가는 순간 left 가 나머지를 정리한다 */
    private void finish(Player p) {
        if (!p.teleport(home(p))) return;
        p.getPersistentDataContainer().set(seen, PersistentDataType.BOOLEAN, true);
        Messages.send(p, "picture-guide.finished");
    }

    private void forget(Player p) {
        viewing.remove(p.getUniqueId());
        pressed.remove(p.getUniqueId());
        for (List<ItemFrame> page : frames) for (ItemFrame f : page) p.hideEntity(plugin, f);
        for (UUID id : viewing.keySet()) {
            Player other = Bukkit.getPlayer(id);
            if (other == null) continue;
            other.showPlayer(plugin, p);
            p.showPlayer(plugin, other);
        }
    }

    // ===== 돌아갈 곳 =====

    static String spot(Location at) {
        return at.getWorld().getKey() + " " + at.getX() + " " + at.getY() + " " + at.getZ() + " " + at.getYaw() + " " + at.getPitch();
    }

    /** @return 월드가 없어졌거나 잘못 적힌 자리면 null */
    static Location spot(String saved, Function<NamespacedKey, World> worlds) {
        String[] part = saved == null ? new String[0] : saved.split(" ");
        NamespacedKey key = part.length == 6 ? NamespacedKey.fromString(part[0]) : null;
        World world = key == null ? null : worlds.apply(key);
        if (world == null) return null;
        try {
            return new Location(world, Double.parseDouble(part[1]), Double.parseDouble(part[2]), Double.parseDouble(part[3]),
                    Float.parseFloat(part[4]), Float.parseFloat(part[5]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private Location home(Player p) {
        Location at = spot(p.getPersistentDataContainer().get(back, PersistentDataType.STRING), Bukkit::getWorld);
        return at == null || inside(at) ? MapConfig.firstSpawnLocation(FestivalGame.mainWorld()) : at;
    }

    // ===== 누르기와 보호 =====

    /** 보고 있는 사람이 한 일이면 막는다. 다른 처리보다 먼저 봐야 하므로 이 리스너를 가장 먼저 등록한다 */
    private boolean stop(Player p, Cancellable event) {
        if (!showing(p)) return false;
        event.setCancelled(true);
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPress(PlayerInteractEntityEvent event) {
        if (stop(event.getPlayer(), event)) press(event.getPlayer(), event.getRightClicked().equals(previous) ? -1 : 1);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPressAt(PlayerInteractAtEntityEvent event) {
        onPress(event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onHit(PrePlayerAttackEntityEvent event) {
        if (stop(event.getPlayer(), event)) press(event.getPlayer(), event.getAttacked().equals(previous) ? -1 : 1);
    }

    /** 누르는 판을 비켜서 눌렀을 때. 이동의 별 같은 손에 든 아이템도 쓰이지 않는다 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(PlayerInteractEvent event) {
        Player p = event.getPlayer();
        if (stop(p, event) && event.getAction() != Action.PHYSICAL && booth != null) press(p, booth.side(p.getLocation().getYaw()));
    }

    /** 누르기가 안 되는 기기에서도 넘길 수 있게, 웅크리기도 다음으로 친다 */
    @EventHandler
    public void onSneak(PlayerToggleSneakEvent event) {
        if (event.isSneaking() && showing(event.getPlayer())) press(event.getPlayer(), 1);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        stop(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p) stop(p, event);
    }

    /** 안내가 끝났거나, /학교 처럼 다른 곳으로 옮겨졌다 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void left(PlayerTeleportEvent event) {
        Player p = event.getPlayer();
        if (!showing(p) || inside(event.getTo())) return;
        forget(p);
        p.getPersistentDataContainer().remove(back);
        offerClub(p);
    }

    /** 관리자 명령 등으로 방에서 죽었으면 부활한 자리에서 처음부터 다시 보여 준다 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        if (!showing(p)) return;
        forget(p);
        p.getPersistentDataContainer().remove(back);
        afterLogin(p);
    }

    /** 돌아갈 곳은 지우지 않는다. 다음 접속 때 쓴다 */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        if (showing(event.getPlayer())) forget(event.getPlayer());
    }

    // ===== /안내 =====

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) {
            Messages.send(sender, "common.players-only");
            return true;
        }
        if (showing(p)) finish(p);
        // 전투나 채집 중에 이 방으로 피하지 못하게, 원래 안전한 학교에서만 본다
        else if (!plugin.festival().atSchool(p.getLocation())) Messages.send(p, "picture-guide.school-only");
        else if (plugin.festival().travelLocked(p)) Messages.send(p, "picture-guide.combat");
        else if (!begin(p)) Messages.send(p, "picture-guide.unavailable");
        return true;
    }
}
