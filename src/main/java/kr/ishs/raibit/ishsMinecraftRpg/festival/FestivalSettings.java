package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.*;

public final class FestivalSettings {
    public record Point(int x, int y, int z) {
        static Point read(ConfigurationSection cfg, String path) {
            List<Integer> v = cfg.getIntegerList(path);
            if (v.size() != 3) throw new IllegalArgumentException(path + " 좌표 세 개가 필요합니다");
            return new Point(v.get(0), v.get(1), v.get(2));
        }

        List<Integer> list() {
            return List.of(x, y, z);
        }

        public Location center(World world) {
            return new Location(world, x + .5, y, z + .5);
        }

        public Block block(World world) {
            return world.getBlockAt(x, y, z);
        }

        public boolean at(Block b) {
            return x == b.getX() && y == b.getY() && z == b.getZ();
        }
    }

    public record Area(int minX, int minZ, int maxX, int maxZ) {
        static Area read(ConfigurationSection cfg, String path) {
            List<Integer> v = cfg.getIntegerList(path);
            if (v.size() != 4 || v.get(0) > v.get(2) || v.get(1) > v.get(3))
                throw new IllegalArgumentException(path + " 영역 좌표를 확인하세요");
            return new Area(v.get(0), v.get(1), v.get(2), v.get(3));
        }

        public boolean contains(int x, int z) {
            return x >= minX && z >= minZ && x <= maxX && z <= maxZ;
        }

        public boolean contains(Location loc) {
            return contains(loc.getBlockX(), loc.getBlockZ());
        }
    }

    public record Base(Point core, Point home, Material color) {}

    /** One 지혜의 샘 lectern from festival.yml {@code library-books}. A sign with the title hangs above it. */
    public record Book(String title, Point at, BlockFace facing, List<String> pages) {}

    /**
     * The rounded outline of the main island from festival.yml {@code island}: the points where
     * {@code |dx/radiusX|^roundness + |dz/radiusZ|^roundness <= 1}. Roundness 2 is an ellipse; larger
     * values fill out the corners.
     */
    public record Shape(int centerX, int centerZ, int radiusX, int radiusZ, double roundness) {
        public boolean contains(int x, int z) {
            return Math.pow(Math.abs(x - centerX) / (double) radiusX, roundness)
                            + Math.pow(Math.abs(z - centerZ) / (double) radiusZ, roundness)
                    <= 1.0;
        }
    }

    /**
     * The sea from festival.yml {@code sea}: {@code area} is filled with water up to {@code level}
     * (the Y of the top water block). The sea is about {@code depth} blocks deep and its floor is
     * mostly {@code floor}; see {@link FestivalSeabed}.
     */
    public record Sea(Area area, int level, int depth, Material floor) {}

    /**
     * The 지혜의 샘 secret from festival.yml {@code library-secret}. Right-clicking the library lectern
     * with {@code item} during a match unlocks the quests marked {@code secret} for that player.
     * {@code item} is a material name (upper case) or an items.yml ID (lower case).
     */
    public record LibrarySecret(
            String item,
            boolean consume,
            String title,
            String subtitle,
            List<String> reveal,
            String locked) {}

    final Map<String, Object> layout;
    public final NamespacedKey wildKey;
    public final Point portal;
    public final List<Book> library;
    public final Area school, arena;
    /** {@code null} when festival.yml has no {@code island}: the land keeps its shape. */
    public final Shape island;
    /** {@code null} when festival.yml has no {@code sea}: /축제 바다 is off. */
    public final Sea sea;
    public final Map<String, Base> bases = new LinkedHashMap<>();
    public final Map<String, String> weapons = new HashMap<>();
    public final Set<String> legendary;
    /** {@code null} when festival.yml has no {@code library-secret}: secret quests are then shown to everyone. */
    public final LibrarySecret librarySecret;
    public final Set<Material> bridges;
    private final TreasureLoot islandTreasure, seaTreasure;
    public final int health, damage, combatSeconds, warmupSeconds;
    /**
     * Siege effect of each club special and legendary item. Without a {@code siege} entry a special item
     * deals {@link #damage} and a legendary one destroys the base.
     */
    public final Map<String, SiegeAbility> siege = new HashMap<>();
    public final int hitCooldownSeconds, repairAmount, repairCooldownSeconds;
    public final Map<Material, Integer> repairCost;
    /** Length of a round in minutes; 0 plays until one club is left. */
    public final int timeLimitMinutes;
    /** Club points for first place, second place and so on. Missing places get none. */
    public final List<Integer> rankPoints;

    public FestivalSettings(FileConfiguration cfg) {
        wildKey = NamespacedKey.fromString(cfg.getString("wild-world", "ishsrpg:baegunsan"));
        if (wildKey == null || wildKey.getNamespace().equals("minecraft"))
            throw new IllegalArgumentException("야생 전용 월드 키가 필요합니다");
        portal = Point.read(cfg, "portal");
        school = Area.read(cfg, "school-area");
        arena = Area.read(cfg, "arena-area");
        if (!school.contains(portal.x, portal.z)
                || !arena.contains(school.minX, school.minZ)
                || !arena.contains(school.maxX, school.maxZ))
            throw new IllegalArgumentException("학교, 포털, 전장 범위가 어긋납니다");
        library = readLibrary(cfg, portal, school);
        island = readShape(cfg);
        sea = readSea(cfg, arena);
        if (island != null && sea == null) throw new IllegalArgumentException("island 를 쓰려면 sea 도 적어야 합니다");
        Set<Point> points = new HashSet<>();
        for (String team : FestivalMatch.TEAMS) {
            ConfigurationSection s = cfg.getConfigurationSection("bases." + team);
            if (s == null) throw new IllegalArgumentException("거점 설정이 없습니다: " + team);
            Base base =
                    new Base(
                            Point.read(s, "core"),
                            Point.read(s, "home"),
                            Material.valueOf(s.getString("color", "")));
            for (Point p : List.of(base.core, base.home)) {
                if (!points.add(p) || school.contains(p.x, p.z) || !arena.contains(p.x, p.z))
                    throw new IllegalArgumentException(team + " 거점은 학교 밖 전장에 따로 지정하세요");
                if (island != null && island.contains(p.x, p.z))
                    throw new IllegalArgumentException(team + " 거점이 본섬(island) 안에 있습니다. 바다 쪽으로 옮기세요");
            }
            if (sea != null && base.core.y != sea.level() + 2)
                throw new IllegalArgumentException(
                        team + " 거점 core 의 높이는 수면보다 두 칸 위(" + (sea.level() + 2) + ")여야 섬이 물 위에 놓입니다");
            bases.put(team, base);
            List<String> teamWeapons = s.getStringList("weapons");
            if (teamWeapons.isEmpty())
                throw new IllegalArgumentException("동아리 공격 아이템이 없습니다: " + team);
            for (String id : teamWeapons) {
                if (weapons.put(id, team) != null)
                    throw new IllegalArgumentException("중복 공격 아이템 " + id);
            }
        }
        librarySecret = readSecret(cfg);
        legendary = Set.copyOf(cfg.getStringList("legendary"));
        if (!Collections.disjoint(weapons.keySet(), legendary))
            throw new IllegalArgumentException("공격 아이템 중복");
        health = positive(cfg, "core-health");
        damage = positive(cfg, "special-damage");
        combatSeconds = Math.max(0, cfg.getInt("combat-seconds", 10));
        warmupSeconds = Math.max(0, cfg.getInt("recall-seconds", 3));
        for (String key : List.of("siege", "repair", "repair.cost"))
            if (cfg.contains(key) && !cfg.isConfigurationSection(key))
                throw new IllegalArgumentException(key + " 는 '키: 값' 목록이어야 합니다");
        ConfigurationSection abilities = cfg.getConfigurationSection("siege");
        if (abilities != null)
            for (String id : abilities.getKeys(false)) {
                if (!weapons.containsKey(id) && !legendary.contains(id))
                    throw new IllegalArgumentException("siege." + id + " 는 어느 동아리의 weapons 에도, legendary 에도 없습니다");
                ConfigurationSection s = abilities.getConfigurationSection(id);
                if (s == null) throw new IllegalArgumentException("siege." + id + " 항목을 확인하세요");
                siege.put(id, SiegeAbility.read(id, s));
            }
        for (String id : weapons.keySet()) siege.putIfAbsent(id, SiegeAbility.basic(damage));
        for (String id : legendary) siege.putIfAbsent(id, SiegeAbility.basic(SiegeAbility.LIMIT));
        hitCooldownSeconds = SiegeAbility.whole(cfg, "hit-cooldown-seconds", 0, 3600, "");
        repairAmount = SiegeAbility.whole(cfg, "repair.amount", 0, SiegeAbility.LIMIT, "");
        repairCooldownSeconds = SiegeAbility.whole(cfg, "repair.cooldown-seconds", 0, 3600, "");
        Map<Material, Integer> cost = new EnumMap<>(Material.class);
        ConfigurationSection repairItems = cfg.getConfigurationSection("repair.cost");
        if (repairItems != null)
            for (String key : repairItems.getKeys(false)) {
                Material material = Material.getMaterial(key);
                int n = SiegeAbility.whole(repairItems, key, 0, 64 * 36, "repair.cost.");
                if (material == null || material.isLegacy() || n < 1
                        || Set.of("AIR", "CAVE_AIR", "VOID_AIR").contains(material.name()))
                    throw new IllegalArgumentException("repair.cost 재료를 확인하세요: " + key);
                cost.put(material, n);
            }
        if (repairAmount > 0 && cost.isEmpty())
            throw new IllegalArgumentException("repair.cost 에 수리 재료를 넣거나 repair.amount 를 0으로 두세요");
        repairCost = Collections.unmodifiableMap(cost);
        timeLimitMinutes = SiegeAbility.whole(cfg, "time-limit-minutes", 0, 24 * 60, "");
        if (cfg.contains("rank-points") && !cfg.isList("rank-points"))
            throw new IllegalArgumentException("rank-points 는 [1위, 2위, ...] 처럼 대괄호 목록으로 적습니다");
        // Without a fallback argument the bundled festival.yml fills in for an older server copy.
        List<?> ranks = Objects.requireNonNullElse(cfg.getList("rank-points"), List.of());
        if (ranks.size() > FestivalMatch.TEAMS.size())
            throw new IllegalArgumentException("rank-points 는 1위부터 " + FestivalMatch.TEAMS.size() + "위까지만 적습니다");
        List<Integer> parsed = new ArrayList<>();
        for (Object value : ranks) {
            if (!(value instanceof Number n) || n.doubleValue() != Math.rint(n.doubleValue())
                    || n.doubleValue() < 0 || n.doubleValue() > SiegeAbility.LIMIT)
                throw new IllegalArgumentException("rank-points 에는 0 이상의 정수만 적습니다: " + value);
            parsed.add(n.intValue());
        }
        rankPoints = List.copyOf(parsed);
        bridges = materials(cfg, "bridge-blocks");
        islandTreasure = TreasureLoot.read(cfg, "treasure-chests.island");
        seaTreasure = TreasureLoot.read(cfg, "treasure-chests.sea");
        layout = readLayout(cfg);
    }

    /** The loot of a treasure chest at height {@code y}: below the water surface it is a sea chest. */
    public TreasureLoot treasureAt(int y) {
        return sea != null && y < sea.level() ? seaTreasure : islandTreasure;
    }

    /** Checks the names only a running server knows. */
    void checkTreasure() {
        islandTreasure.check();
        seaTreasure.check();
    }

    static List<Book> readLibrary(ConfigurationSection cfg, Point portal, Area school) {
        List<Book> books = new ArrayList<>();
        Set<Point> used = new HashSet<>(Set.of(portal));
        for (Map<?, ?> entry : cfg.getMapList("library-books")) {
            String title = entry.get("title") instanceof String s ? s.trim() : "";
            String where = "library-books 의 '" + title + "'";
            // Minecraft refuses longer book titles.
            if (title.isEmpty() || title.length() > 32)
                throw new IllegalArgumentException("library-books 의 title 을 1~32자로 적으세요: " + title);
            if (!(entry.get("at") instanceof List<?> at) || at.size() != 3 || !at.stream().allMatch(Integer.class::isInstance))
                throw new IllegalArgumentException(where + " at 은 [X, Y, Z] 여야 합니다");
            Point point = new Point((Integer) at.get(0), (Integer) at.get(1), (Integer) at.get(2));
            if (!school.contains(point.x, point.z) || !used.add(point))
                throw new IllegalArgumentException(where + " 자리는 학교 안에서 포털이나 다른 독서대와 겹치지 않아야 합니다");
            BlockFace facing = switch (String.valueOf(entry.get("facing"))) {
                case "north" -> BlockFace.NORTH;
                case "south" -> BlockFace.SOUTH;
                case "east" -> BlockFace.EAST;
                case "west" -> BlockFace.WEST;
                default -> throw new IllegalArgumentException(where + " facing 은 north, south, east, west 중 하나여야 합니다");
            };
            if (!(entry.get("pages") instanceof List<?> pages) || pages.isEmpty() || !pages.stream().allMatch(String.class::isInstance))
                throw new IllegalArgumentException(where + " pages 의 각 줄은 큰따옴표로 감싸 한 쪽 이상 적으세요");
            books.add(new Book(title, point, facing, pages.stream().map(p -> Messages.color((String) p)).toList()));
        }
        return List.copyOf(books);
    }

    public boolean isLibrary(Block block) {
        return library.stream().anyMatch(book -> book.at().at(block));
    }

    static Shape readShape(ConfigurationSection cfg) {
        if (!cfg.isSet("island")) return null;
        List<Integer> center = cfg.getIntegerList("island.center");
        List<Integer> radius = cfg.getIntegerList("island.radius");
        double roundness = cfg.getDouble("island.roundness", 2.0);
        if (center.size() != 2 || radius.size() != 2 || radius.get(0) < 1 || radius.get(1) < 1)
            throw new IllegalArgumentException("island 의 center [X, Z] 와 radius [가로, 세로] 를 확인하세요");
        if (roundness < 1.0 || roundness > 20.0)
            throw new IllegalArgumentException("island.roundness 는 1 이상 20 이하여야 합니다 (2 = 타원)");
        return new Shape(center.get(0), center.get(1), radius.get(0), radius.get(1), roundness);
    }

    static Sea readSea(ConfigurationSection cfg, Area arena) {
        if (!cfg.isSet("sea")) return null;
        Area area = Area.read(cfg, "sea.area");
        if (!area.contains(arena.minX, arena.minZ) || !area.contains(arena.maxX, arena.maxZ))
            throw new IllegalArgumentException("sea.area 는 arena-area 전체를 덮어야 합니다");
        String name = cfg.getString("sea.floor", "SAND");
        Material floor = Material.getMaterial(name);
        // Whether it is a solid block is asked when the sea is made: that needs a running server.
        if (floor == null || floor.isLegacy())
            throw new IllegalArgumentException("sea.floor 블록 이름을 확인하세요 (대문자 영어 이름): " + name);
        if (!cfg.isInt("sea.level")) throw new IllegalArgumentException("sea.level 에 수면 높이(Y)를 정수로 적으세요");
        int depth = cfg.getInt("sea.depth", 11);
        if (depth < 4 || depth > 40) throw new IllegalArgumentException("sea.depth 는 4~40 이어야 합니다");
        return new Sea(area, cfg.getInt("sea.level"), depth, floor);
    }

    static Map<String, Object> readLayout(ConfigurationSection cfg) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("wild-world", cfg.getString("wild-world", "ishsrpg:baegunsan"));
        for (String key : List.of("school-area", "arena-area", "portal"))
            result.put(key, List.copyOf(cfg.getIntegerList(key)));
        for (String team : FestivalMatch.TEAMS) {
            String base = "bases." + team + ".";
            result.put(base + "core", List.copyOf(cfg.getIntegerList(base + "core")));
            result.put(base + "home", List.copyOf(cfg.getIntegerList(base + "home")));
            result.put(base + "color", cfg.getString(base + "color", ""));
        }
        return Collections.unmodifiableMap(result);
    }

    static boolean useSavedLayout(
            FileConfiguration cfg, Map<String, Object> saved, boolean reloading) {
        saved = new LinkedHashMap<>(saved);
        saved.remove("library"); // Rounds saved by older versions; the books are not part of the arena.
        if (saved.isEmpty() || saved.equals(readLayout(cfg))) return false;
        if (reloading) throw new IllegalArgumentException("진행 중인 경기의 야생 월드와 전장 좌표를 확인하세요");
        saved.forEach(cfg::set);
        return true;
    }

    /**
     * Reads {@code library-secret}. Every key is read with an explicit fallback so the bundled
     * defaults never fill in a section the planner deleted: no section turns the secret off.
     */
    static LibrarySecret readSecret(ConfigurationSection cfg) {
        if (!cfg.isSet("library-secret")) return null;
        ConfigurationSection s = cfg.getConfigurationSection("library-secret");
        if (s == null) throw new IllegalArgumentException("library-secret 는 '키: 값' 목록이어야 합니다");
        String item = s.getString("item", "APPLE").trim();
        Material material = Material.getMaterial(item);
        if (material == null
                ? !item.matches("[a-z0-9_]+")
                : material.isLegacy() || Set.of("AIR", "CAVE_AIR", "VOID_AIR").contains(item))
            throw new IllegalArgumentException(
                    "library-secret.item 아이템 이름을 확인하세요 (일반 아이템은 대문자 영어 이름, RPG 아이템은 items.yml 의 ID): " + item);
        Object consume = s.get("consume", true);
        if (!(consume instanceof Boolean))
            throw new IllegalArgumentException("library-secret.consume 는 true 또는 false 여야 합니다: " + consume);
        List<String> reveal = new ArrayList<>();
        Object story = s.get("reveal", null);
        if (story instanceof String line) reveal.add(line);
        else if (story instanceof List<?> lines)
            for (Object line : lines) {
                if (line instanceof Map || line instanceof List)
                    throw new IllegalArgumentException(
                            "library-secret.reveal 의 각 줄은 큰따옴표로 감싸 주세요 (줄 안의 ': ' 때문일 수 있습니다): " + line);
                reveal.add(String.valueOf(line));
            }
        if (reveal.stream().allMatch(String::isBlank))
            throw new IllegalArgumentException("library-secret.reveal 에 독서대가 들려줄 이야기를 한 줄 이상 적으세요");
        String locked = s.getString("locked", "");
        if (locked.isBlank())
            throw new IllegalArgumentException("library-secret.locked 에 비밀을 모르는 사람에게 NPC가 할 말을 적으세요");
        return new LibrarySecret(
                item,
                (Boolean) consume,
                s.getString("title", ""),
                s.getString("subtitle", ""),
                List.copyOf(reveal),
                locked);
    }

    private static int positive(FileConfiguration cfg, String key) {
        int v = cfg.getInt(key);
        if (v < 1) throw new IllegalArgumentException(key + " 값은 1 이상이어야 합니다");
        return v;
    }

    private static Set<Material> materials(FileConfiguration cfg, String key) {
        Set<Material> set = EnumSet.noneOf(Material.class);
        for (String value : cfg.getStringList(key)) set.add(Material.valueOf(value));
        return set;
    }

    public String coreAt(Block block) {
        for (var entry : bases.entrySet())
            if (entry.getValue().core.at(block)) return entry.getKey();
        return null;
    }
}
