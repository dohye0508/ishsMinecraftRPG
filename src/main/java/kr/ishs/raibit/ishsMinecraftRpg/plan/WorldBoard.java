package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.GlowItemFrame;
import org.bukkit.entity.ItemFrame;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.MapMeta;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 전체 지도 게시판: 벽을 세우고 지도를 든 액자를 빈틈없이 붙여 큰 그림 하나로 보이게 한다 (plans.yml 의 board).
 *
 * <p>액자는 저장하지 않고 없으면 다시 만든다. 벽은 빈자리에만 세우고, 세운 자리를 월드에 적어 두었다가
 * 게시판을 옮기거나 끄면 그 블록만 걷어 낸다.
 */
public final class WorldBoard {

    private static final int SIZE = FloorPlans.SIZE;
    private static final long CHECK_TICKS = 40L;

    /**
     * @param x     그림 왼쪽 위 칸의 액자가 있는 블록 (y, z 도 같다). 벽은 그 한 칸 뒤에 선다
     * @param face  그림이 바라보는 쪽
     */
    record Settings(int x, int y, int z, BlockFace face, int width, int height, Material block) {
        /** 보는 사람의 오른쪽 */
        BlockFace right() {
            return switch (face) {
                case NORTH -> BlockFace.WEST;
                case SOUTH -> BlockFace.EAST;
                case EAST -> BlockFace.NORTH;
                default -> BlockFace.SOUTH;
            };
        }

        /** 왼쪽에서 column 번째, 위에서 row 번째 액자의 블록 [x, y, z] */
        int[] frame(int column, int row) {
            return new int[]{x + right().getModX() * column, y - row, z + right().getModZ() * column};
        }

        /** 그 액자 뒤의 벽 블록. 테두리까지 -1 부터 width, height 까지 쓴다 */
        int[] wall(int column, int row) {
            int[] at = frame(column, row);
            return new int[]{at[0] - face.getModX(), at[1], at[2] - face.getModZ()};
        }
    }

    private final IshsMinecraftRpg plugin;
    private final NamespacedKey mapIds, wallBlocks, wallType;
    private Settings settings;
    private byte[] pixels;
    private MapView[] maps;
    private ItemFrame[] frames;
    private BukkitTask task;

    public WorldBoard(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
        mapIds = new NamespacedKey(plugin, "world_board_ids");
        wallBlocks = new NamespacedKey(plugin, "world_board_wall");
        wallType = new NamespacedKey(plugin, "world_board_wall_type");
    }

    /** 설정을 읽어 게시판을 다시 세운다 */
    public void refresh(ConfigurationSection config, FloorPlans.Files files) {
        remove();
        settings = null;
        try {
            settings = read(config);
            if (settings != null) pixels = picture(files, settings);
        } catch (IOException | IllegalArgumentException e) {
            settings = null;
            plugin.getLogger().warning("[plans.yml] 전체 지도 게시판을 세우지 않습니다: " + e.getMessage());
            return; // 잘못 적은 동안 서 있던 벽을 허물지는 않는다
        }
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20L, CHECK_TICKS);
    }

    /** 액자를 거둔다. 벽은 그대로 둔다 */
    public void remove() {
        if (task != null) task.cancel();
        task = null;
        if (frames != null) for (ItemFrame f : frames) if (f != null) f.remove();
        frames = null;
        maps = null;
    }

    /** @return 꺼져 있으면 null */
    static Settings read(ConfigurationSection c) {
        if (c == null || !c.getBoolean("enabled", true)) return null;
        List<Integer> corner = c.getIntegerList("corner"), size = c.getIntegerList("size");
        if (corner.size() != 3) throw new IllegalArgumentException(c.getName() + ".corner 는 [X, Y, Z] 여야 합니다");
        if (size.size() != 2 || size.get(0) < 1 || size.get(1) < 1 || size.get(0) * size.get(1) > 200) {
            throw new IllegalArgumentException(c.getName() + ".size 는 [가로, 세로] 이고 곱해서 200 이하여야 합니다");
        }
        BlockFace face = switch (c.getString("facing", "").toLowerCase(Locale.ROOT)) {
            case "north" -> BlockFace.NORTH;
            case "south" -> BlockFace.SOUTH;
            case "east" -> BlockFace.EAST;
            case "west" -> BlockFace.WEST;
            default -> throw new IllegalArgumentException(c.getName() + ".facing 은 north, south, east, west 중 하나여야 합니다");
        };
        Material block = Material.matchMaterial(c.getString("block", "DARK_OAK_PLANKS"));
        if (block == null) throw new IllegalArgumentException(c.getName() + ".block 을 알 수 없습니다: " + c.getString("block"));
        return new Settings(corner.get(0), corner.get(1), corner.get(2), face, size.get(0), size.get(1), block);
    }

    /** 그림 파일을 열고, 크기가 지도 장수와 맞는지 확인한다 */
    static BufferedImage open(FloorPlans.Files files, String path, Settings s) throws IOException {
        BufferedImage image;
        try (InputStream in = files.open(path)) {
            if (in == null) throw new IOException(path + " 파일이 없습니다");
            image = ImageIO.read(in);
        }
        if (image == null) throw new IOException(path + " 는 PNG 그림이 아닙니다");
        int w = s.width() * SIZE, h = s.height() * SIZE;
        if (image.getWidth() != w || image.getHeight() != h) {
            throw new IOException(path + " 는 " + w + "x" + h + " 픽셀이어야 합니다 (지금 " + image.getWidth() + "x" + image.getHeight() + ")");
        }
        return image;
    }

    static byte[] picture(FloorPlans.Files files, Settings s) throws IOException {
        BufferedImage image = open(files, "plans/world_board.png", s);
        int w = image.getWidth();
        byte[] out = new byte[w * image.getHeight()];
        Map<Integer, Byte> palette = new HashMap<>();
        for (int i = 0; i < out.length; i++) {
            out[i] = palette.computeIfAbsent(image.getRGB(i % w, i / w) & 0xFFFFFF, WorldBoard::match);
        }
        return out;
    }

    @SuppressWarnings("deprecation") // 색 번호로 바로 그려야 빠르다
    private static byte match(int rgb) {
        return MapPalette.matchColor(new Color(rgb));
    }

    private void tick() {
        World world = FestivalGame.mainWorld();
        if (world == null || !loaded(world)) return;
        if (frames == null) {
            if (!clearOldWall(world)) return;
            if (settings == null) {
                task.cancel();
                return;
            }
            buildWall(world);
            maps = maps(world, mapIds, List.of(pixels), settings);
            frames = new ItemFrame[maps.length];
        }
        for (int i = 0; i < frames.length; i++) if (frames[i] == null || !frames[i].isValid()) frames[i] = hang(world, settings, i, maps[i], true);
    }

    /** 벽과 액자가 놓일 청크가 모두 불러와져 있는지. 사람이 없는 곳을 억지로 불러오지 않는다 */
    private boolean loaded(World world) {
        if (settings == null) return true;
        for (int c = -1; c <= settings.width(); c++) {
            int[] wall = settings.wall(c, 0), frame = settings.frame(c, 0);
            if (!world.isChunkLoaded(wall[0] >> 4, wall[2] >> 4) || !world.isChunkLoaded(frame[0] >> 4, frame[2] >> 4)) return false;
        }
        return true;
    }

    /** 전에 세운 벽이 지금 설정과 다르면 허문다. @return 그 자리의 청크가 아직 불러와지지 않았으면 false */
    private boolean clearOldWall(World world) {
        PersistentDataContainer data = world.getPersistentDataContainer();
        int[] old = data.get(wallBlocks, PersistentDataType.INTEGER_ARRAY);
        if (old == null) return true;
        Material type = Material.matchMaterial(data.getOrDefault(wallType, PersistentDataType.STRING, ""));
        List<int[]> now = settings == null ? List.of() : wall();
        if (settings != null && type == settings.block() && covers(now, old)) return true;
        for (int i = 0; i + 2 < old.length; i += 3) if (!world.isChunkLoaded(old[i] >> 4, old[i + 2] >> 4)) return false;
        for (int i = 0; i + 2 < old.length; i += 3) {
            Block b = world.getBlockAt(old[i], old[i + 1], old[i + 2]);
            if (b.getType() == type) b.setType(Material.AIR);
        }
        data.remove(wallBlocks);
        data.remove(wallType);
        return true;
    }

    /** 세워 둔 블록이 모두 새 벽 안에 있는지 */
    private static boolean covers(List<int[]> wall, int[] old) {
        for (int i = 0; i + 2 < old.length; i += 3) {
            int[] at = {old[i], old[i + 1], old[i + 2]};
            if (wall.stream().noneMatch(b -> Arrays.equals(b, at))) return false;
        }
        return true;
    }

    private List<int[]> wall() {
        List<int[]> out = new ArrayList<>();
        for (int r = -1; r <= settings.height(); r++) for (int c = -1; c <= settings.width(); c++) out.add(settings.wall(c, r));
        return out;
    }

    private void buildWall(World world) {
        PersistentDataContainer data = world.getPersistentDataContainer();
        int[] placed = data.getOrDefault(wallBlocks, PersistentDataType.INTEGER_ARRAY, new int[0]);
        int count = placed.length;
        placed = Arrays.copyOf(placed, count + (settings.width() + 2) * (settings.height() + 2) * 3);
        for (int[] at : wall()) {
            Block b = world.getBlockAt(at[0], at[1], at[2]);
            if (!b.isEmpty()) continue; // 이미 있는 블록은 건드리지 않는다
            b.setType(settings.block(), false);
            for (int v : at) placed[count++] = v;
        }
        if (count == 0) return;
        data.set(wallBlocks, PersistentDataType.INTEGER_ARRAY, Arrays.copyOf(placed, count));
        data.set(wallType, PersistentDataType.STRING, settings.block().name());
    }

    /**
     * 그림마다 가로 x 세로 장의 지도. 그림 순서대로, 한 그림 안에서는 왼쪽 위부터 늘어놓는다.
     * 지도는 만들 때마다 월드에 파일로 남으므로, 번호를 월드의 key 에 적어 두고 계속 다시 쓴다.
     */
    @SuppressWarnings("deprecation") // 번호로 지도를 찾는 다른 방법이 없다
    static MapView[] maps(World world, NamespacedKey key, List<byte[]> pictures, Settings settings) {
        PersistentDataContainer data = world.getPersistentDataContainer();
        int[] ids = data.getOrDefault(key, PersistentDataType.INTEGER_ARRAY, new int[0]);
        int each = settings.width() * settings.height();
        MapView[] out = new MapView[pictures.size() * each];
        int[] used = Arrays.copyOf(ids, Math.max(ids.length, out.length));
        for (int i = 0; i < out.length; i++) {
            MapView view = i < ids.length ? Bukkit.getMap(ids[i]) : null;
            if (view == null) view = Bukkit.createMap(world);
            used[i] = view.getId();
            for (MapRenderer r : new ArrayList<>(view.getRenderers())) view.removeRenderer(r);
            int tile = i % each;
            view.addRenderer(new Tile(pictures.get(i / each), settings.width() * SIZE,
                    tile % settings.width() * SIZE, tile / settings.width() * SIZE));
            view.setTrackingPosition(false);
            view.setUnlimitedTracking(false);
            view.setLocked(true);
            out[i] = view;
        }
        data.set(key, PersistentDataType.INTEGER_ARRAY, used);
        return out;
    }

    /** @param forAll false 면 {@code Player.showEntity} 로 보여 준 사람에게만 보인다 */
    static ItemFrame hang(World world, Settings settings, int index, MapView view, boolean forAll) {
        int[] at = settings.frame(index % settings.width(), index / settings.width());
        ItemStack map = new ItemStack(Material.FILLED_MAP);
        MapMeta meta = (MapMeta) map.getItemMeta();
        meta.setMapView(view);
        map.setItemMeta(meta);
        return world.spawn(new Location(world, at[0], at[1], at[2]), GlowItemFrame.class, f -> {
            f.setPersistent(false);
            f.setVisibleByDefault(forAll);
            f.setFacingDirection(settings.face(), true);
            f.setFixed(true);
            f.setInvulnerable(true);
            f.setVisible(false);
            f.setItemDropChance(0f);
            f.setItem(map, false);
        });
    }

    /** 큰 그림에서 지도 한 장만큼. 바뀌지 않으므로 한 번만 그린다 */
    private static final class Tile extends MapRenderer {
        private final byte[] pixels;
        private final int stride, left, top;
        private boolean drawn;

        Tile(byte[] pixels, int stride, int left, int top) {
            super(false); // 누가 보든 같은 그림
            this.pixels = pixels;
            this.stride = stride;
            this.left = left;
            this.top = top;
        }

        @Override
        @SuppressWarnings("deprecation")
        public void render(MapView view, MapCanvas canvas, Player player) {
            if (drawn) return;
            drawn = true;
            for (int y = 0; y < SIZE; y++) for (int x = 0; x < SIZE; x++) canvas.setPixel(x, y, pixels[(top + y) * stride + left + x]);
        }
    }
}
