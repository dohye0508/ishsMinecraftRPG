package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;
import kr.ishs.raibit.ishsMinecraftRpg.plan.QuestDestination;
import kr.ishs.raibit.ishsMinecraftRpg.player.QuestCommand;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.title.Title;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.Damageable;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionType;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** School NPCs open these repeatable delivery quests from their BetonQuest conversations. */
public final class SchoolQuests implements CommandExecutor, Listener {
    /**
     * One trade: {@code cost} for {@code amount} of {@code result}, plus the {@code returns} (such as
     * an empty bucket) at {@code station}. {@code id} is the key in festival-quests.yml; several offers
     * may give the same item. {@code giver} is an NPC who only hands the quest out, or empty when it
     * starts at {@code station}. {@code limit} says how often it may be completed in one round. {@code
     * secret} offers stay hidden until the player learns the library secret. {@code lure} is null for
     * a plain trade at the NPC. A {@code craft} offer has no NPC ({@code station} is empty): the player
     * puts the cost into a crafting grid. {@code after} is the quest a player must have accepted before
     * this step of it, or empty. {@code objective} is the BetonQuest objective that runs while the player
     * has this quest from a conversation, or empty.
     */
    record Offer(
            String id,
            String station,
            String giver,
            String team,
            String title,
            String story,
            String result,
            int amount,
            Map<String, Integer> cost,
            Map<String, Integer> returns,
            SchoolSupply.Limit limit,
            boolean secret,
            Lure lure,
            boolean craft,
            String after,
            String objective) {
        boolean at(String npc) {
            return station.equals(npc) || giver.equals(npc);
        }

        /** The NPC who asks for help with this quest. */
        String starter() {
            return giver.isEmpty() ? station : giver;
        }

        boolean unlocked(Set<String> accepted) {
            return after.isEmpty() || accepted.contains(after);
        }

        /** A club's own titled quest: every member has it from the start of the round. */
        boolean assignedTo(String club) {
            return !team.isEmpty() && team.equals(club) && !title.isEmpty();
        }
    }

    /** Ingredients that one material name cannot tell apart, by the name quests use for them. */
    private static final Map<String, String> WILD_NAMES =
            Map.of("WATER_BOTTLE", "물병", "FISH_BUCKET", "물고기가 든 양동이");

    private static final List<Material> FISH_BUCKETS = List.of(
            Material.COD_BUCKET, Material.SALMON_BUCKET, Material.TROPICAL_FISH_BUCKET, Material.PUFFERFISH_BUCKET);
    private static final Set<Material> FISH_BUCKET_SET = EnumSet.of(
            Material.COD_BUCKET, Material.SALMON_BUCKET, Material.TROPICAL_FISH_BUCKET, Material.PUFFERFISH_BUCKET);

    private static final Component CRAFTING_TABLE_NAME = Component.text("조합대");
    private static final String CRAFTING_TABLE_PLAIN = "조합대";

    private record CachedDisplay(String rawName, Component component, String plain) {}

    private static final Map<String, CachedDisplay> DISPLAY_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, CachedDisplay> STATION_CACHE = new ConcurrentHashMap<>();

    /** Whether {@code id} names an ordinary material a quest can ask for. */
    static boolean isWild(String id) {
        return WILD_NAMES.containsKey(id) || Material.getMaterial(id) != null;
    }

    private record Menu(String station, List<Offer> offers) {}

    private final FestivalGame game;
    private final NamespacedKey acceptedQuests;
    private final NamespacedKey librarySecret;
    private final Map<UUID, Menu> open = new HashMap<>();
    private List<Offer> offers = List.of();
    private Map<String, List<Offer>> offersByResult = Map.of();
    private Map<String, List<Offer>> offersByResultByAmount = Map.of();
    private List<Offer> objectiveOffers = List.of();
    /** Per-player cached ingredient stock and accepted quest set, invalidated on slot/quest changes. */
    private final Map<UUID, Map<String, Integer>> cachedStock = new HashMap<>();
    private final Map<UUID, Set<String>> cachedAccepted = new HashMap<>();
    /** NPCs who open a villager trade window instead of the quest menu. */
    private Set<String> merchants = Set.of();
    /** NPCs whose offers are one club's, but who have something to say to everyone. */
    private Set<String> openNpcs = Set.of();
    /** The merchant each player is trading with. */
    private final Map<UUID, String> trading = new HashMap<>();
    /** When each player was last told why a crafting result is missing. */
    private final Map<UUID, Long> craftNotice = new HashMap<>();
    private final LureScene scene;
    /** School special resources, each with the NPC station that makes it. */
    private Map<String, String> special = Map.of();
    /** Round seconds at the previous tick, to announce each quest opening once; -1 when unknown. */
    private long lastElapsed = -1;
    /** Precomputed ingredients of legendary quests so tick() avoids scanning all offers every second. */
    private Set<String> legendPieces = Set.of();
    /** The round in which each player was last told about their club's quests. */
    private final Map<UUID, Integer> handedOut = new HashMap<>();

    SchoolQuests(FestivalGame game) {
        this.game = game;
        scene = new LureScene(game);
        acceptedQuests = new NamespacedKey(game.plugin, "school_quest_offers");
        librarySecret = new NamespacedKey(game.plugin, "library_secret");
    }

    /** Preserves declaration order (matches QuestRoute.next, amount, sources, and showSupplyGuide). */
    static Map<String, List<Offer>> indexByResult(List<Offer> offers) {
        return buildResultIndex(offers, false);
    }

    /** Stably sorted by Offer::amount ascending (matches SchoolQuests.todo). */
    static Map<String, List<Offer>> indexByResultByAmount(List<Offer> offers) {
        return buildResultIndex(offers, true);
    }

    private static Map<String, List<Offer>> buildResultIndex(List<Offer> offers, boolean sortByAmount) {
        Map<String, List<Offer>> grouped = new LinkedHashMap<>();
        for (Offer o : offers) {
            grouped.computeIfAbsent(o.result, k -> new ArrayList<>()).add(o);
        }
        Map<String, List<Offer>> indexed = new LinkedHashMap<>(grouped.size() * 2);
        for (Map.Entry<String, List<Offer>> entry : grouped.entrySet()) {
            List<Offer> list = entry.getValue();
            if (sortByAmount && list.size() > 1) list.sort(Comparator.comparingInt(Offer::amount));
            indexed.put(entry.getKey(), List.copyOf(list));
        }
        return Map.copyOf(indexed);
    }

    public void load(
            FileConfiguration config, Set<String> itemIds, Set<String> stationIds, FestivalSettings settings) {
        List<Offer> next = parse(config, itemIds, stationIds);
        checkLures(next, settings);
        Set<String> traders = merchants(config, next);
        Set<String> talkers = openNpcs(config, stationIds);
        special = specialResources(config, next, itemIds);
        Set<String> pieces = new HashSet<>();
        List<Offer> withObjectives = new ArrayList<>();
        for (Offer o : next) {
            if (settings.legendary.contains(o.result)) pieces.addAll(o.cost.keySet());
            if (!o.objective.isEmpty()) withObjectives.add(o);
        }
        legendPieces = Set.copyOf(pieces);
        offersByResult = indexByResult(next);
        offersByResultByAmount = indexByResultByAmount(next);
        objectiveOffers = List.copyOf(withObjectives);
        DISPLAY_CACHE.clear();
        STATION_CACHE.clear();
        cachedStock.clear();
        cachedAccepted.clear();
        scene.clear();
        offers = next;
        merchants = traders;
        openNpcs = talkers;
        Set<UUID> viewers = new HashSet<>(open.keySet());
        viewers.addAll(trading.keySet());
        for (UUID id : viewers) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.closeInventory();
        }
        open.clear();
        trading.clear();
        // The items of this file version are only ready after the whole reload.
        Bukkit.getScheduler().runTask(game.plugin, this::registerCrafts);
    }

    @EventHandler
    public void inventoryChanged(io.papermc.paper.event.player.PlayerInventorySlotChangeEvent e) {
        cachedStock.remove(e.getPlayer().getUniqueId());
    }

    /**
     * Reads {@code merchants}: NPCs whose offers are villager trades. The trade window has room for two
     * kinds of ordinary items, and cannot tell a quest as a step of another or show a secret.
     */
    static Set<String> merchants(ConfigurationSection config, List<Offer> offers) {
        if (!config.contains("merchants", true)) return Set.of();
        if (!config.isList("merchants"))
            throw new IllegalArgumentException("merchants 는 [NPC키, ...] 처럼 대괄호 목록으로 적습니다");
        Set<String> out = new LinkedHashSet<>(config.getStringList("merchants"));
        for (String npc : out) {
            List<Offer> trades = offers.stream().filter(o -> o.at(npc)).toList();
            if (trades.isEmpty()) throw new IllegalArgumentException("merchants 의 NPC에게 거래가 없습니다: " + npc);
            for (Offer o : trades)
                if (!o.giver.isEmpty() || o.secret || o.lure != null || !o.after.isEmpty()
                        || o.cost.isEmpty() || o.cost.size() > 2
                        || o.cost.entrySet().stream().anyMatch(c -> !isWild(c.getKey())
                                || c.getValue() > (WILD_NAMES.containsKey(c.getKey()) ? 1 : 64)))
                    throw new IllegalArgumentException("상인의 거래는 일반 재료 한두 가지(각각 64개 이하, 물병과 물고기 양동이는 1개)만 쓰고 "
                            + "giver, secret, lure, after 를 쓸 수 없습니다: " + o.id);
        }
        return Collections.unmodifiableSet(out);
    }

    static Set<String> openNpcs(ConfigurationSection config, Set<String> stationIds) {
        if (!config.contains("open-npcs", true)) return Set.of();
        if (!config.isList("open-npcs"))
            throw new IllegalArgumentException("open-npcs 는 [NPC키, ...] 처럼 대괄호 목록으로 적습니다");
        Set<String> out = Set.copyOf(config.getStringList("open-npcs"));
        for (String npc : out)
            if (!stationIds.contains(npc)) throw new IllegalArgumentException("open-npcs 의 NPC가 npcs.yml 에 없습니다: " + npc);
        return out;
    }

    /** Scene blocks must be inside the school, and each block can only mean one thing. */
    static void checkLures(List<Offer> offers, FestivalSettings settings) {
        Set<FestivalSettings.Point> used = new HashSet<>(List.of(settings.portal, settings.library));
        for (Offer o : offers) {
            if (o.lure == null) continue;
            for (var p : List.of(o.lure.pot(), o.lure.desk()))
                if (!settings.school.contains(p.x(), p.z()) || !used.add(p))
                    throw new IllegalArgumentException(
                            "quests." + o.id + ".lure 의 pot 과 desk 는 학교 안에서 포털, 독서대, 다른 장면과 겹치지 않는 자리여야 합니다");
        }
    }

    static List<Offer> parse(ConfigurationSection config, Set<String> itemIds, Set<String> stationIds) {
        List<Offer> next = new ArrayList<>();
        ConfigurationSection all = config.getConfigurationSection("quests");
        if (all == null)
            throw new IllegalArgumentException("festival-quests.yml의 quests 항목을 확인하세요");
        for (String id : all.getKeys(false)) {
            ConfigurationSection s = all.getConfigurationSection(id);
            if (s == null) throw new IllegalArgumentException("의뢰 항목을 확인하세요: " + id);
            String result = s.getString("reward", id);
            String station = s.getString("npc", "");
            String team = s.getString("team", "");
            String giver = s.getString("giver", "");
            Object craftFlag = s.get("craft", false);
            if (!(craftFlag instanceof Boolean craft))
                throw new IllegalArgumentException("의뢰의 craft 는 true 또는 false 여야 합니다: " + id);
            if (craft && !(station + giver).isEmpty())
                throw new IllegalArgumentException("조합대에서 만드는 의뢰에는 npc 와 giver 를 적지 않습니다: " + id);
            if ((!craft && !stationIds.contains(station))
                    || (!giver.isEmpty() && !stationIds.contains(giver))
                    || (!team.isEmpty() && !FestivalMatch.TEAMS.contains(team)))
                throw new IllegalArgumentException("의뢰 NPC와 참가 팀을 확인하세요: " + id);
            if (!itemIds.contains(result))
                throw new IllegalArgumentException("보상 아이템 누락 " + result);
            int amount = SiegeAbility.whole(s, "amount", 1, 64, "quests." + id + ".");
            if (amount < 1) throw new IllegalArgumentException("quests." + id + ".amount 는 1 이상이어야 합니다");
            // An NPC who gives something for free says so with "cost: {}"; a missing cost is a mistake.
            if (!s.isConfigurationSection("cost"))
                throw new IllegalArgumentException("의뢰 재료 목록이 없습니다: " + id);
            Map<String, Integer> cost = amounts(s, "cost");
            for (String key : cost.keySet())
                if (!isWild(key) && !itemIds.contains(key))
                    throw new IllegalArgumentException("의뢰 재료 오류 " + key);
            if (cost.isEmpty() && !team.isEmpty())
                throw new IllegalArgumentException("동아리 의뢰에는 재료가 있어야 합니다: " + id);
            Map<String, Integer> returns = amounts(s, "returns");
            for (String key : returns.keySet())
                if (Material.getMaterial(key) == null)
                    throw new IllegalArgumentException("quests." + id + ".returns 에는 일반 아이템만 적습니다: " + key);
            Object secret = s.get("secret", false);
            if (!(secret instanceof Boolean))
                throw new IllegalArgumentException("의뢰의 secret 은 true 또는 false 여야 합니다: " + id);
            Lure lure = Lure.read(s, id);
            if (lure != null && (amount != 1 || !returns.isEmpty()))
                throw new IllegalArgumentException("quests." + id + " 는 lure 와 amount, returns 를 함께 쓸 수 없습니다");
            if (craft && (lure != null || amount != 1 || !returns.isEmpty() || cost.isEmpty()
                    || !itemIds.containsAll(cost.keySet())
                    || cost.values().stream().mapToInt(Integer::intValue).sum() > 9))
                throw new IllegalArgumentException(
                        "조합대에서 만드는 의뢰는 items.yml 의 재료 9개 이하로 하나만 만들고 lure, returns 를 쓸 수 없습니다: " + id);
            next.add(new Offer(id, station, giver.equals(station) ? "" : giver, team, s.getString("title", ""),
                    s.getString("story", ""), result, amount, cost, returns,
                    SchoolSupply.Limit.read(s, id), (Boolean) secret, lure, craft, s.getString("after", ""),
                    s.getString("objective", "")));
        }
        checkSteps(next);
        Set<String> secretResults = new HashSet<>();
        for (Offer offer : next) if (offer.secret) secretResults.add(offer.result);
        for (Offer offer : next) {
            // The menu lists every ingredient by name, so a public recipe would give a secret away.
            if (!offer.secret && !Collections.disjoint(offer.cost.keySet(), secretResults))
                throw new IllegalArgumentException(
                        "비밀 의뢰의 보상을 재료로 쓰는 의뢰도 secret: true 여야 합니다: " + offer.id);
        }
        for (String team : FestivalMatch.TEAMS) {
            Map<String, Integer> slots = new HashMap<>();
            for (Offer offer : next) {
                if (!offer.team.isEmpty() && !offer.team.equals(team)) continue;
                for (String npc : List.of(offer.station, offer.giver))
                    if (!npc.isEmpty() && slots.merge(npc, 1, Integer::sum) > 54)
                        throw new IllegalArgumentException(
                                "학교 의뢰 창의 54칸을 초과했습니다: " + npc + " / " + team);
            }
        }
        return List.copyOf(next);
    }

    /** A step can only wait for a quest that everyone can accept, and must not name a hidden one. */
    private static void checkSteps(List<Offer> offers) {
        for (Offer step : offers) {
            if (step.after.isEmpty()) continue;
            Offer quest = offers.stream().filter(o -> o.id.equals(step.after)).findFirst().orElse(null);
            if (quest == null || quest == step || quest.title.isEmpty() || !quest.team.isEmpty() || quest.craft)
                throw new IllegalArgumentException("quests." + step.id
                        + ".after 에는 모든 동아리가 받는, title 이 있는 다른 의뢰의 ID를 적습니다: " + step.after);
            if (step.craft || step.lure != null)
                throw new IllegalArgumentException("craft 나 lure 가 있는 의뢰에는 after 를 쓸 수 없습니다: " + step.id);
            if (quest.secret && !step.secret)
                throw new IllegalArgumentException("비밀 의뢰를 after 로 쓰는 의뢰도 secret: true 여야 합니다: " + step.id);
        }
    }

    /** Whether talking to {@code station} is how {@code quest} begins, with later steps waiting for it. */
    static boolean startsAt(List<Offer> offers, Offer quest, String station) {
        return quest.starter().equals(station) && offers.stream().anyMatch(o -> o.after.equals(quest.id));
    }

    /** Reads {@code {ID: count}}; a missing key is empty. Only the server's own file counts. */
    private static Map<String, Integer> amounts(ConfigurationSection quest, String key) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (!quest.contains(key, true)) return out;
        ConfigurationSection s = quest.getConfigurationSection(key);
        if (s == null)
            throw new IllegalArgumentException(
                    "quests." + quest.getName() + "." + key + " 는 {아이템: 개수} 처럼 적습니다");
        for (String id : s.getKeys(false)) {
            int n = s.getInt(id);
            if (n < 1) throw new IllegalArgumentException("의뢰 재료 오류 " + id);
            out.put(id, n);
        }
        return out;
    }

    /**
     * Reads {@code special-resources}: items made only by a shared school quest from wild materials.
     * Returns each one with the station that makes it, in the listed order.
     */
    static Map<String, String> specialResources(ConfigurationSection config, List<Offer> offers, Set<String> itemIds) {
        // Only the server's own file counts: an older festival-quests.yml without special resources
        // keeps its old recipes rather than borrowing a list from the bundled defaults.
        if (!config.contains("special-resources", true)) return Map.of();
        if (!config.isList("special-resources"))
            throw new IllegalArgumentException("special-resources 는 [아이템ID, ...] 처럼 대괄호 목록으로 적습니다");
        Map<String, String> out = new LinkedHashMap<>();
        for (String id : config.getStringList("special-resources")) {
            if (!itemIds.contains(id)) throw new IllegalArgumentException("special-resources 의 아이템이 items.yml 에 없습니다: " + id);
            Offer made = offers.stream().filter(o -> o.result.equals(id)).findFirst().orElse(null);
            if (made == null)
                throw new IllegalArgumentException("특수 자원 " + id + " 를 주는 학교 의뢰가 quests 에 없습니다");
            if (!made.team.isEmpty())
                throw new IllegalArgumentException("특수 자원 " + id + " 의뢰는 모든 동아리가 받을 수 있어야 합니다 (team 을 지우세요)");
            for (String ingredient : made.cost.keySet())
                if (Material.getMaterial(ingredient) == null)
                    throw new IllegalArgumentException("특수 자원 " + id + " 의 재료는 야생 재료(대문자)만 씁니다: " + ingredient);
            if (made.limit.perTeam() < 1)
                throw new IllegalArgumentException(
                        "특수 자원 " + id + " 의뢰에는 한 팀이 쌓아 두지 못하게 limit.per-team 이 있어야 합니다");
            if (out.put(id, made.station) != null)
                throw new IllegalArgumentException("special-resources 에 같은 아이템이 두 번 있습니다: " + id);
        }
        return Collections.unmodifiableMap(out);
    }

    /** Pacing recipes for every quest, for {@link PacingModel}. */
    Map<String, PacingModel.Recipe> recipes() {
        return recipes(offers);
    }

    /**
     * One recipe for each item. When several offers give the same item, the one that gives fewest
     * counts, since the model makes items one at a time.
     */
    static Map<String, PacingModel.Recipe> recipes(List<Offer> offers) {
        Map<String, PacingModel.Recipe> out = new HashMap<>();
        offers.stream()
                .sorted(Comparator.comparingInt(Offer::amount))
                .forEach(o -> out.putIfAbsent(o.result, new PacingModel.Recipe(o.team, o.cost, o.limit)));
        return out;
    }

    /** The club whose members alone may talk to {@code station}, or null when anyone may. */
    public String clubOf(String station) {
        return openNpcs.contains(station) ? null : clubOf(offers, station);
    }

    static String clubOf(List<Offer> offers, String station) {
        Set<String> teams = new HashSet<>();
        for (Offer o : offers) if (o.at(station)) teams.add(o.team);
        return teams.size() == 1 && !teams.contains("") ? teams.iterator().next() : null;
    }

    /** What a club's NPC says to everyone else. */
    public void brushOff(Player p, String station, String club) {
        p.sendMessage(Component.text("[").append(stationName(station))
                .append(Component.text("] 미안, " + club + " 부원하고만 할 이야기야.")));
    }

    /**
     * Offers {@code station} shows a member of {@code team}: shared offers and that team's own, with
     * {@code secret} ones only for players who know the library secret.
     */
    static List<Offer> visible(
            List<Offer> offers, String station, String team, boolean knowsSecret) {
        return offers.stream()
                .filter(
                        o ->
                                o.at(station)
                                        && (o.team.isEmpty() || o.team.equals(team))
                                        && (knowsSecret || !o.secret))
                .toList();
    }

    /** Everyone knows the secret when festival.yml has no {@code library-secret}. */
    public boolean knowsSecret(Player p) {
        return game.settings().librarySecret == null
                || learnedIn(p.getPersistentDataContainer(), librarySecret, game.match.round());
    }

    /** The secret is remembered with the round it was learned in, so a new round starts without it. */
    static boolean learnedIn(PersistentDataContainer data, NamespacedKey key, int round) {
        return data.has(key, PersistentDataType.INTEGER)
                && Objects.equals(data.get(key, PersistentDataType.INTEGER), round);
    }

    /**
     * Tells the library secret to a match player holding the unlock item in the main hand. The first
     * time it takes one item when configured and remembers the player. Returns false, so the lectern
     * opens as usual, without a secret, outside a match or with any other item.
     */
    boolean readSecret(Player p) {
        FestivalSettings.LibrarySecret secret = game.settings().librarySecret;
        ItemStack hand = p.getInventory().getItemInMainHand();
        if (secret == null || !game.playing(p) || !secret.item().equals(ingredientId(hand)))
            return false;
        var data = p.getPersistentDataContainer();
        boolean first = !learnedIn(data, librarySecret, game.match.round());
        if (first) {
            if (secret.consume()) {
                hand.setAmount(hand.getAmount() - 1);
                p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
            }
            data.set(librarySecret, PersistentDataType.INTEGER, game.match.round());
        }
        var legacy = LegacyComponentSerializer.legacySection();
        if (!secret.title().isBlank() || !secret.subtitle().isBlank())
            p.showTitle(
                    Title.title(
                            legacy.deserialize(Messages.color(secret.title())),
                            legacy.deserialize(Messages.color(secret.subtitle())),
                            Title.Times.times(
                                    Duration.ofMillis(300), Duration.ofSeconds(4), Duration.ofMillis(800))));
        p.playSound(
                p.getLocation(),
                first ? Sound.UI_TOAST_CHALLENGE_COMPLETE : Sound.ITEM_BOOK_PAGE_TURN,
                1f,
                1f);
        for (String line : secret.reveal()) p.sendMessage(Messages.color(line));
        return true;
    }

    /** Lets a rehearsal player find the secret again. Returns whether they knew it. */
    public boolean forgetSecret(Player p) {
        var data = p.getPersistentDataContainer();
        boolean knew = learnedIn(data, librarySecret, game.match.round());
        data.remove(librarySecret);
        if (knew) refreshTracking(p);
        return knew;
    }

    /** Whether {@code p} may look at what {@code station} wants, also when no round is running. */
    private boolean nearby(Player p, String station) {
        NpcConfig.Npc npc = NpcConfig.all().get(station);
        if (npc == null || !game.auth(p) || p.getGameMode() == GameMode.SPECTATOR || !game.atSchool(p.getLocation()))
            return false;
        return p.getLocation()
                        .distanceSquared(
                                new Location(FestivalGame.mainWorld(), npc.x, npc.y, npc.z))
                <= 49;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) || args.length < 2 || args.length > 3) return true;
        Player p = BedrockSupport.findOnline(args[0]);
        if (p != null)
            Bukkit.getScheduler().runTaskLater(game.plugin, () -> {
                if (args.length == 2) show(p, args[1]);
                else handIn(p, args[1], args[2]);
            }, 2L);
        return true;
    }

    /** The team {@code p} plays for, or their club when they are not in the running round. */
    private String teamOf(Player p) {
        return game.playing(p) ? game.match.team(p.getUniqueId()) : FestivalGame.club(p);
    }

    /** Merchants trade with their club at any time, but not with someone left out of the running round. */
    static boolean merchantOpen(boolean playing, boolean roundRunning) {
        return playing || !roundRunning;
    }

    /** Why someone outside a running round cannot hand anything in. */
    private String notPlaying() {
        return game.match.running()
                ? "이번 경기의 참가자가 아니라서 재료를 건넬 수 없습니다. 지금은 내용만 볼 수 있습니다."
                : "아직 경기가 시작되지 않았습니다. 지금은 내용만 볼 수 있고, 재료는 경기 중에 건넬 수 있습니다.";
    }

    List<Offer> offers() {
        return offers;
    }

    static Component display(String id) {
        CachedDisplay cached = DISPLAY_CACHE.get(id);
        String wild = WILD_NAMES.get(id);
        if (wild != null) {
            if (cached != null && wild.equals(cached.rawName())) return cached.component();
            Component comp = Component.text(wild);
            DISPLAY_CACHE.put(id, new CachedDisplay(wild, comp, wild));
            return comp;
        }
        Material material = Material.getMaterial(id);
        if (material != null) {
            String key = material.translationKey();
            if (cached != null && key.equals(cached.rawName())) return cached.component();
            Component comp = Component.translatable(key);
            DISPLAY_CACHE.put(id, new CachedDisplay(key, comp, null));
            return comp;
        }
        String raw = CustomItems.getDisplayName(id);
        if (raw == null) return Component.text(id);
        if (cached != null && raw.equals(cached.rawName())) return cached.component();
        Component comp = LegacyComponentSerializer.legacySection().deserialize(raw);
        String plain = PlainTextComponentSerializer.plainText().serialize(comp);
        DISPLAY_CACHE.put(id, new CachedDisplay(raw, comp, plain));
        return comp;
    }

    private static String plainDisplay(String id) {
        String wild = WILD_NAMES.get(id);
        if (wild != null) return wild;
        if (Material.getMaterial(id) != null) {
            return PlainTextComponentSerializer.plainText().serialize(display(id));
        }
        String raw = CustomItems.getDisplayName(id);
        if (raw == null) return id;
        CachedDisplay cached = DISPLAY_CACHE.get(id);
        if (cached != null && raw.equals(cached.rawName()) && cached.plain() != null) return cached.plain();
        Component comp = LegacyComponentSerializer.legacySection().deserialize(raw);
        String plain = PlainTextComponentSerializer.plainText().serialize(comp);
        DISPLAY_CACHE.put(id, new CachedDisplay(raw, comp, plain));
        return plain;
    }

    static Component stationName(String station) {
        if (station.isEmpty()) return CRAFTING_TABLE_NAME;
        NpcConfig.Npc npc = NpcConfig.all().get(station);
        String raw = npc == null ? station : npc.name;
        CachedDisplay cached = STATION_CACHE.get(station);
        if (cached != null && raw.equals(cached.rawName())) return cached.component();
        Component comp = LegacyComponentSerializer.legacySection()
                .deserialize(npc == null ? station : Messages.color(npc.name));
        String plain = PlainTextComponentSerializer.plainText().serialize(comp);
        STATION_CACHE.put(station, new CachedDisplay(raw, comp, plain));
        return comp;
    }

    private static Component where(Offer o) {
        return stationName(o.station);
    }

    private static String plainName(String station) {
        if (station.isEmpty()) return CRAFTING_TABLE_PLAIN;
        NpcConfig.Npc npc = NpcConfig.all().get(station);
        String raw = npc == null ? station : npc.name;
        CachedDisplay cached = STATION_CACHE.get(station);
        if (cached != null && raw.equals(cached.rawName()) && cached.plain() != null) return cached.plain();
        Component comp = LegacyComponentSerializer.legacySection()
                .deserialize(npc == null ? station : Messages.color(npc.name));
        String plain = PlainTextComponentSerializer.plainText().serialize(comp);
        STATION_CACHE.put(station, new CachedDisplay(raw, comp, plain));
        return plain;
    }

    private Set<String> accepted(Player p) {
        return cachedAccepted.computeIfAbsent(p.getUniqueId(), id -> Set.copyOf(
                p.getPersistentDataContainer()
                        .getOrDefault(acceptedQuests, PersistentDataType.LIST.strings(), List.of())));
    }

    /** A new round starts without the quests accepted in the last one. */
    void forgetAccepted(Player p) {
        UUID uuid = p.getUniqueId();
        tracking.remove(uuid);
        cachedAccepted.remove(uuid);
        cachedStock.remove(uuid);
        p.getPersistentDataContainer().remove(acceptedQuests);
    }

    private void saveAccepted(Player p, Set<String> ids) {
        UUID uuid = p.getUniqueId();
        if (ids.isEmpty()) {
            cachedAccepted.remove(uuid);
            p.getPersistentDataContainer().remove(acceptedQuests);
        } else {
            Set<String> copy = Set.copyOf(ids);
            cachedAccepted.put(uuid, copy);
            p.getPersistentDataContainer()
                    .set(acceptedQuests, PersistentDataType.LIST.strings(), List.copyOf(copy));
        }
    }

    private static String ingredientId(ItemStack item) {
        if (item == null) return null;
        Material mat = item.getType();
        if (mat.isAir()) return null;
        String custom = CustomItems.getId(item);
        if (custom != null) return custom;
        // The fish inside and the water are item data, so these always carry some.
        if (FISH_BUCKET_SET.contains(mat)) return "FISH_BUCKET";
        if (!item.hasItemMeta()) return mat == Material.POTION ? null : mat.name();
        ItemMeta meta = item.getItemMeta();
        if (mat == Material.POTION)
            return meta instanceof PotionMeta potion && potion.getBasePotionType() == PotionType.WATER
                            && !potion.hasCustomEffects() && !potion.hasDisplayName()
                    ? "WATER_BOTTLE"
                    : null;
        // A used tool still counts; a renamed or enchanted one is someone's own gear.
        if (!(meta instanceof Damageable tool) || !tool.hasDamage()) return null;
        tool.resetDamage();
        ItemStack fresh = item.clone();
        fresh.setItemMeta(tool);
        return fresh.hasItemMeta() ? null : mat.name();
    }

    Map<String, Integer> stockOf(Player p) {
        return cachedStock.computeIfAbsent(p.getUniqueId(), id -> countIngredients(p));
    }

    static Map<String, Integer> countIngredients(Player p) {
        Map<String, Integer> stock = new HashMap<>();
        for (ItemStack item : p.getInventory().getStorageContents()) {
            String id = ingredientId(item);
            if (id != null) stock.merge(id, item.getAmount(), Integer::sum);
        }
        return stock;
    }

    /** "교실 라면  0 / 1 · 야자실 라면 선배": what a special resource needs is where to get it. */
    private Component amount(String id, int needed, Map<String, Integer> stock) {
        int have = stock.getOrDefault(id, 0);
        Component line =
                display(id)
                        .append(
                                Component.text(
                                        "  " + have + " / " + needed,
                                        have >= needed ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
        List<Offer> list = offersByResult.getOrDefault(id, List.of());
        if (list.isEmpty()) return line;
        return line.append(Component.text(" · ", NamedTextColor.GRAY)).append(where(list.getFirst()));
    }

    /** The offers that give {@code id}. */
    private java.util.stream.Stream<Offer> sources(String id) {
        return offersByResult.getOrDefault(id, List.of()).stream();
    }

    /**
     * An untitled trade on the way to another quest, such as the ramen bag. It is not a quest of its
     * own in /퀘스트; the quest that needs it lists it.
     */
    private boolean isStep(Offer offer) {
        return offer.title.isEmpty() && offers.stream().anyMatch(o -> o.cost.containsKey(offer.result));
    }

    /**
     * Lists what {@code cost} needs, and under each missing item that another NPC gives, what that
     * NPC wants for it, so a quest with several steps reads as one list.
     */
    private void showCost(Player p, Map<String, Integer> cost, Map<String, Integer> stock, int depth) {
        String indent = "  ".repeat(depth);
        cost.forEach((id, n) -> {
            p.sendMessage(Component.text(indent).append(amount(id, n, stock)));
            if (depth >= 5 || stock.getOrDefault(id, 0) >= n) return;
            List<Offer> ways = sources(id).filter(o -> !o.cost.isEmpty()).toList();
            for (int i = 0; i < ways.size(); i++) {
                if (ways.size() > 1)
                    p.sendMessage(Component.text(
                            indent + "  방법 " + (i + 1) + " · " + ways.get(i).amount + "개 받음", NamedTextColor.GRAY));
                showCost(p, ways.get(i).cost, stock, depth + 1);
            }
        });
    }

    /** "2:05", rounded up so a wait never shows as 0:00. */
    private static String waitText(long millis) {
        return FestivalGame.clock((millis + 999) / 1000);
    }

    /** Why {@code check} blocks a completion, for chat and the menu. */
    static String reason(SchoolSupply.Check check, SchoolSupply.Limit limit) {
        return switch (check.block()) {
            case NOT_OPEN -> "경기 시작 " + limit.opensAtMinute() + "분 뒤에 열립니다 (" + waitText(check.waitMillis()) + " 남음)";
            case TEAM_COOLDOWN -> "우리 팀이 방금 받았습니다. " + waitText(check.waitMillis()) + " 뒤에 다시 받을 수 있습니다";
            case MATCH_CAP -> limit.perMatch() == 1
                    ? "이미 누군가 얻었습니다. 이 아이템은 단 하나뿐입니다"
                    : "이번 경기에 나올 수 있는 " + limit.perMatch() + "개가 모두 나갔습니다";
            case TEAM_CAP -> "이번 경기에 우리 팀이 받을 수 있는 " + limit.perTeam() + "번을 모두 받았습니다";
            case PLAYER_CAP -> "이번 경기에 한 사람이 받을 수 있는 " + limit.perPlayer() + "번을 모두 받았습니다";
        };
    }

    /** "우리 팀 2/6 · 3분마다 하나 · 나 1/2", or null for a quest without limits. */
    static String limitLine(SchoolSupply.Limit limit, SchoolSupply.Check check) {
        if (limit.none()) return null;
        List<String> parts = new ArrayList<>();
        if (limit.perMatch() > 0) parts.add("모든 동아리를 통틀어 " + limit.perMatch() + "개뿐");
        if (limit.perTeam() > 0) parts.add("우리 팀 " + check.teamUsed() + "/" + limit.perTeam());
        if (limit.teamCooldownSeconds() > 0)
            parts.add(limit.teamCooldownSeconds() % 60 == 0
                    ? limit.teamCooldownSeconds() / 60 + "분마다 하나"
                    : limit.teamCooldownSeconds() + "초마다 하나");
        if (limit.perPlayer() > 0) parts.add("나 " + check.playerUsed() + "/" + limit.perPlayer());
        if (limit.opensAtMinute() > 0) parts.add("경기 " + limit.opensAtMinute() + "분부터");
        return String.join(" · ", parts);
    }

    SchoolSupply.Check check(Player p, Offer offer) {
        return game.supply.check(
                offer.id, offer.limit, game.match.team(p.getUniqueId()), p.getUniqueId(), System.currentTimeMillis());
    }

    private record Tracking(Offer quest, Offer step, QuestDestination destination) {}

    private final Map<UUID, Tracking> tracking = new HashMap<>();

    private List<Offer> activeOffers(Player p) {
        if (!game.playing(p)) return List.of();
        Set<String> active = new LinkedHashSet<>(accepted(p));
        // 솥에 재료를 내면 수락 목록에서 빠지지만, 팀원이 책상에서 보상을 가져갈 때까지 추적한다.
        Tracking t = tracking.get(p.getUniqueId());
        if (t != null && t.quest.lure != null && unclaimed(p, t.quest)) active.add(t.quest.id);
        for (Offer o : objectiveOffers)
            if (QuestCommand.objectiveLeft(p, o.objective) != null) active.add(o.id);
        return QuestRoute.active(offers, active, game.match.team(p.getUniqueId()), knowsSecret(p));
    }

    public void track(Player p, String choice) {
        List<Offer> active = activeOffers(p);
        for (int i = 0; i < active.size(); i++) {
            Offer o = active.get(i);
            // 채팅을 다시 눌렀을 때 목록 순서가 바뀌어도 같은 의뢰를 고른다.
            if (choice.equals(String.valueOf(i + 1)) || choice.equals("@" + o.id)) {
                updateTracking(p, active, o, true);
                return;
            }
        }
        p.sendMessage("/퀘스트에서 진행 중인 의뢰 번호를 확인하세요.");
    }

    public void stopTracking(Player p) {
        p.sendMessage(tracking.remove(p.getUniqueId()) == null ? "추적 중인 의뢰가 없습니다." : "의뢰 추적을 해제했습니다.");
    }

    /** 지도 렌더링 중에는 인벤토리를 다시 읽지 않는다. */
    public QuestDestination destination(Player p) {
        Tracking t = tracking.get(p.getUniqueId());
        return t == null || !game.playing(p) ? null : t.destination;
    }

    private void refreshTracking(Player p) {
        Tracking t = tracking.get(p.getUniqueId());
        if (t == null) return;
        List<Offer> active = activeOffers(p);
        for (Offer o : active) {
            if (t.quest.id.equals(o.id)) {
                updateTracking(p, active, o, false);
                return;
            }
        }
        tracking.remove(p.getUniqueId());
    }

    private void updateTracking(Player p, List<Offer> active, Offer quest, boolean selected) {
        SchoolSupply.Check limit = check(p, quest);
        boolean paid = quest.lure != null && unclaimed(p, quest);
        if (!paid && !limit.allowed() && limit.waitMillis() == 0) {
            if (!selected) tracking.remove(p.getUniqueId());
            p.sendMessage(reason(limit, quest.limit));
            return;
        }
        String team = game.match.team(p.getUniqueId());
        QuestRoute.Step step = paid ? new QuestRoute.Step(quest, quest.station)
                : QuestRoute.next(offersByResult, active, quest, stockOf(p), team, knowsSecret(p));
        QuestDestination target = destination(step.offer(), step.station(), team);
        Tracking next = new Tracking(quest, step.offer(), target);
        Tracking old = tracking.put(p.getUniqueId(), next);
        if (selected || !next.equals(old)) {
            p.sendMessage(Component.text("추적 중 · ", NamedTextColor.AQUA).append(name(quest)));
            showDestination(p, step.offer(), target);
        }
    }

    private QuestDestination destination(Offer step, String station, String team) {
        if (step.lure != null) {
            boolean desk = scene.active(team, step);
            FestivalSettings.Point point = desk ? step.lure.desk() : step.lure.pot();
            return new QuestDestination(desk ? "책상" : "솥", point.x() + .5, point.y(), point.z() + .5);
        }
        var npc = NpcConfig.all().get(station);
        if (npc == null || (!npc.world.isEmpty() && !FestivalGame.isMain(Bukkit.getWorld(npc.world)))) return null;
        String place = npc.place.isBlank() ? "X " + (int) npc.x + " Y " + (int) npc.y + " Z " + (int) npc.z : npc.place;
        return new QuestDestination(plainName(station) + " · " + place, npc.x, npc.y, npc.z);
    }

    private void showDestination(Player p, Offer step, QuestDestination target) {
        String guide = target != null ? target.guide(p.getLocation())
                : step.craft ? "조합대에서 재료를 합치세요." : "학교 지도에 표시할 위치가 없습니다.";
        p.sendMessage(Component.text("  ").append(display(step.result)).append(Component.text(" · " + guide, NamedTextColor.AQUA)));
    }

    public boolean showProgress(Player p, Set<String> displayedObjectives) {
        List<Offer> active = activeOffers(p);
        if (active.isEmpty()) return false;
        Map<String, Integer> stock = stockOf(p);
        Tracking t = tracking.get(p.getUniqueId());
        p.sendMessage(Component.text("의뢰 번호를 누르거나 /퀘스트 추적 <번호>를 입력하세요. 해제는 /퀘스트 해제", NamedTextColor.AQUA));
        int number = 0;
        for (Offer offer : active) {
            boolean selected = t != null && t.quest.id.equals(offer.id);
            Component button = Component.text("[" + (++number) + (selected ? " 추적 중" : "") + "] ", NamedTextColor.AQUA)
                    .clickEvent(ClickEvent.runCommand("/퀘스트 추적 @" + offer.id));
            Component line = button.append(name(offer)).append(Component.text(" · ")).append(where(offer));
            if (!offer.objective.isEmpty()) {
                Integer left = QuestCommand.objectiveLeft(p, offer.objective);
                if (left != null) {
                    displayedObjectives.add(offer.objective);
                    line = line.append(Component.text(" (남음: " + left + ")", NamedTextColor.YELLOW));
                }
            }
            p.sendMessage(line);
            if (selected) showDestination(p, t.step, t.destination);
            if (offer.lure != null && unclaimed(p, offer)) {
                if (!selected) showDestination(p, offer, destination(offer, offer.station, game.match.team(p.getUniqueId())));
                continue;
            }
            showCost(p, offer.cost, stock, 1);
            SchoolSupply.Check check = check(p, offer);
            if (offer.lure != null) p.sendMessage(Component.text("  " + potText(offer), NamedTextColor.AQUA));
            if (!check.allowed())
                p.sendMessage(Component.text("  " + reason(check, offer.limit), NamedTextColor.RED));
        }
        return true;
    }

    /**
     * What to do next for one quest: the stations to go to with what the player already carries (the
     * crafting table is the empty name), or else what to gather, with the number needed.
     */
    record Todo(Set<String> visit, Map<String, Integer> gather) {}

    static Todo todo(List<Offer> offers, Offer quest, Map<String, Integer> stock) {
        return todo(indexByResultByAmount(offers), quest, stock);
    }

    static Todo todo(Map<String, List<Offer>> byResult, Offer quest, Map<String, Integer> stock) {
        Todo out = new Todo(new LinkedHashSet<>(), new LinkedHashMap<>());
        plan(byResult, quest, 1, stock, out, 0);
        return out;
    }

    static boolean affords(Offer offer, Map<String, Integer> stock) {
        for (Map.Entry<String, Integer> c : offer.cost.entrySet()) {
            if (stock.getOrDefault(c.getKey(), 0) < c.getValue()) return false;
        }
        return true;
    }

    private static void plan(
            Map<String, List<Offer>> byResult, Offer offer, int times, Map<String, Integer> stock, Todo out, int depth) {
        if (affords(offer, stock)) {
            out.visit.add(offer.station);
            return;
        }
        offer.cost.forEach((id, n) -> {
            int missing = n * times - stock.getOrDefault(id, 0);
            if (missing <= 0) return;
            List<Offer> candidates = byResult.getOrDefault(id, List.of());
            Offer first = null;
            Offer ready = null;
            for (Offer o : candidates) {
                if (!o.team.isEmpty() && !o.team.equals(offer.team)) continue;
                if (first == null) first = o;
                if (affords(o, stock)) {
                    ready = o;
                    break;
                }
            }
            if (ready != null) out.visit.add(ready.station);
            else if (first == null || depth >= 5) out.gather.merge(id, n * times, Integer::sum);
            else plan(byResult, first, (missing + first.amount - 1) / first.amount, stock, out, depth + 1);
        });
    }

    private static final int SIDEBAR_TITLE = 13;
    private static final int SIDEBAR_ITEMS = 3;

    /**
     * The quests {@code p} has now, two lines each (its name and what to do next), in at most {@code
     * room} lines. Quests taken from an NPC come before the club's own. Empty when there are none.
     */
    public List<Component> sidebar(Player p, int room) {
        boolean playing = game.playing(p);
        String team = playing ? game.match.team(p.getUniqueId()) : "";
        Set<String> active = playing ? accepted(p) : Set.of();
        boolean knowsSecret = knowsSecret(p);
        List<Offer> mine = new ArrayList<>();
        List<Offer> club = new ArrayList<>();
        for (Offer o : offers) {
            if (o.secret && !knowsSecret) continue;
            if (playing && o.assignedTo(team)) club.add(o);
            else if ((active.contains(o.id) && (o.team.isEmpty() || o.team.equals(team)))
                    || (!o.objective.isEmpty() && QuestCommand.objectiveLeft(p, o.objective) != null)) mine.add(o);
        }
        mine.addAll(club);
        if (mine.isEmpty()) return List.of();
        List<Component> out = new ArrayList<>();
        int fits = Math.max(0, room) / 2;
        if (fits < mine.size()) fits = Math.max(0, room - 1) / 2;
        Map<String, Integer> stock = stockOf(p);
        for (Offer o : mine.subList(0, Math.min(fits, mine.size()))) {
            SchoolSupply.Check check = playing ? check(p, o) : null;
            String wait = check == null || check.waitMillis() <= 0 ? ""
                    : Messages.get("scoreboard.quest-wait", "time", waitText(check.waitMillis()));
            out.add(line(Messages.get("scoreboard.quest-name", "name", sidebarName(o), "wait", wait)));
            out.add(nextStep(todo(offersByResultByAmount, o, stock), stock));
        }
        if (fits < mine.size()) out.add(line(Messages.get("scoreboard.quest-more", "count", mine.size() - fits)));
        return out;
    }

    private static Component line(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text);
    }

    /** The item for a club's quest, and the title, cut short, for a story quest. */
    private static String sidebarName(Offer o) {
        if (o.title.isEmpty() || !o.team.isEmpty()) return plainDisplay(o.result);
        return shorten(o.title);
    }

    static String shorten(String title) {
        if (title.length() <= SIDEBAR_TITLE) return title;
        int space = title.lastIndexOf(' ', SIDEBAR_TITLE - 1);
        return title.substring(0, space > 0 ? space : SIDEBAR_TITLE - 1) + "…";
    }

    private static Component nextStep(Todo todo, Map<String, Integer> stock) {
        if (!todo.visit.isEmpty()) {
            String first = todo.visit.iterator().next();
            if (first.isEmpty()) return line(Messages.get("scoreboard.quest-craft"));
            return line(todo.visit.size() == 1
                    ? Messages.get("scoreboard.quest-visit", "npc", plainName(first))
                    : Messages.get("scoreboard.quest-visit-many", "npc", plainName(first), "count", todo.visit.size() - 1));
        }
        // Material names stay translatable, so each player reads them in their own language.
        Component items = Component.empty();
        int shown = 0;
        for (var e : todo.gather.entrySet()) {
            if (shown == SIDEBAR_ITEMS) {
                items = items.append(Component.text(" 외 " + (todo.gather.size() - shown) + "가지"));
                break;
            }
            if (shown++ > 0) items = items.append(Component.text(", "));
            Component name = isWild(e.getKey()) ? display(e.getKey()) : Component.text(plainDisplay(e.getKey()));
            items = items.append(name);
            if (e.getValue() > 1)
                items = items.append(Component.text(" " + stock.getOrDefault(e.getKey(), 0) + "/" + e.getValue()));
        }
        Component list = items;
        return line(Messages.get("scoreboard.quest-gather")).replaceText(r -> r.matchLiteral("{items}").replacement(list));
    }

    /**
     * Where each school special resource comes from, and how many the player's team has left this
     * round. Shown in /퀘스트 during a round. Returns whether anything was shown.
     */
    public boolean showSupplyGuide(Player p) {
        if (special.isEmpty() || !game.playing(p)) return false;
        p.sendMessage(Component.text("학교 특수 자원 · 야생 재료를 학교 NPC에게 가져가면 만들어 줍니다", NamedTextColor.GOLD));
        for (var e : special.entrySet()) {
            List<Offer> list = offersByResult.getOrDefault(e.getKey(), List.of());
            if (list.isEmpty()) continue;
            Offer offer = list.getFirst();
            SchoolSupply.Check check = check(p, offer);
            String status = check.allowed() ? limitLine(offer.limit, check) : reason(check, offer.limit);
            Component line =
                    Component.text(" · ")
                            .append(display(e.getKey()))
                            .append(Component.text(" ← ", NamedTextColor.GRAY))
                            .append(stationName(e.getValue()));
            if (status != null)
                line = line.append(Component.text("  " + status, check.allowed() ? NamedTextColor.GRAY : NamedTextColor.RED));
            p.sendMessage(line);
        }
        return true;
    }

    /**
     * Called every second: tells everyone when quests that open later in the round open. The message
     * names the kind of quest, not the NPC, so quests hidden from some players stay hidden.
     */
    void tick(long now) {
        if (!trading.isEmpty()) {
            for (var e : List.copyOf(trading.entrySet())) {
                Player p = Bukkit.getPlayer(e.getKey());
                if (p != null && !mayTrade(p, e.getValue())) p.closeInventory();
            }
        }
        if (game.match.running())
            for (Player p : Bukkit.getOnlinePlayers())
                if (game.playing(p) && !Objects.equals(handedOut.put(p.getUniqueId(), game.match.round()), game.match.round()))
                    handOut(p);
        long elapsed = game.match.running() ? game.supply.elapsedSeconds(now) : -1;
        if (!tracking.isEmpty()) {
            for (UUID id : List.copyOf(tracking.keySet())) {
                Player player = Bukkit.getPlayer(id);
                if (player == null) tracking.remove(id);
                else refreshTracking(player);
            }
        }
        long before = lastElapsed;
        lastElapsed = elapsed;
        if (before < 0 || elapsed < 0) return;
        Set<String> legendary = game.settings().legendary;
        Set<String> pieces = legendPieces;
        Map<Integer, Set<String>> opening = new TreeMap<>();
        for (Offer o : offers) {
            int at = o.limit.opensAtMinute() * 60;
            if (at <= 0 || before >= at || elapsed < at) continue;
            String kind = legendary.contains(o.result)
                    ? "지혜의 샘 사서가 전설을 엮어 줍니다"
                    : pieces.contains(o.result) ? "전설 조각 의뢰를 받을 수 있습니다" : "새 학교 의뢰를 받을 수 있습니다";
            opening.computeIfAbsent(o.limit.opensAtMinute(), k -> new LinkedHashSet<>()).add(kind);
        }
        opening.forEach(
                (minute, kinds) -> {
                    Bukkit.broadcast(Component.text(
                            "[학교 소식] 경기 " + minute + "분! 이제 " + String.join(", ", kinds) + ".", NamedTextColor.GOLD));
                    for (Player q : Bukkit.getOnlinePlayers())
                        q.playSound(q.getLocation(), Sound.BLOCK_BELL_USE, 1f, 1f);
                });
    }

    /** Tells a club member about the club's own quests, which nobody has to accept. */
    private void handOut(Player p) {
        String team = game.match.team(p.getUniqueId());
        List<Offer> own = offers.stream().filter(o -> o.assignedTo(team)).toList();
        if (own.isEmpty()) return;
        p.sendMessage(Component.text("[" + team + " 전용 퀘스트가 도착했습니다]", NamedTextColor.GOLD));
        for (Offer o : own) {
            p.sendMessage(Component.text(" · ").append(name(o)));
            p.sendMessage(Component.text("   " + o.story, NamedTextColor.GRAY));
            if (o.craft) p.discoverRecipe(craftKey(o));
        }
        p.sendMessage("할 일은 화면 오른쪽에, 자세한 재료는 /퀘스트에 나옵니다.");
    }

    /** "“세 명의 검정” 블랙홀", or just the item for an untitled trade. */
    private static Component name(Offer o) {
        Component item = display(o.result);
        return o.title.isEmpty() ? item : Component.text("“" + o.title + "” ", NamedTextColor.YELLOW).append(item);
    }

    private Set<String> handedOver = Set.of();

    /** 이 NPC들의 클릭과 거래는 다른 플러그인(quasar-world)이 맡는다. 빈 집합이면 모두 원래대로 돌아온다. */
    public void handOver(Set<String> npcs) {
        handedOver = Set.copyOf(npcs);
    }

    public boolean handedOver(String npc) {
        return handedOver.contains(npc);
    }

    /**
     * quasar-world 가 QUASAR 의뢰 둘을 직접 진행할 때 쓰는 창구. 경기 참가와 팀 대기 시간은 다른 의뢰와 똑같이 지킨다.
     * commit 이 false 면 받을 수 있는지만 보고, true 면 기록하고 완료 처리한다. 재료와 보상은 부르는 쪽이 옮긴다.
     */
    public boolean quasarExchange(Player p, boolean bucket, boolean commit) {
        String id = bucket ? "quasar_bucket" : "quasar_lens";
        Offer offer = offers.stream().filter(o -> id.equals(o.id)).findFirst().orElse(null);
        if (offer == null || !game.playing(p) || !"QUASAR".equals(game.match.team(p.getUniqueId()))) {
            p.sendMessage("경기에 참가 중인 QUASAR 부원만 교환할 수 있습니다.");
            return false;
        }
        SchoolSupply.Check limit = check(p, offer);
        if (!limit.allowed()) {
            p.sendMessage(Component.text(reason(limit, offer.limit), NamedTextColor.RED));
            return false;
        }
        if (!commit) return true;
        if (!saved(p, () -> record(p, offer))) return false;
        finish(p, offer);
        return true;
    }

    private void show(Player p, String station) {
        if (!p.isOnline() || !nearby(p, station)) {
            p.sendMessage(TOO_FAR);
            return;
        }
        String team = teamOf(p);
        String club = clubOf(offers, station);
        if (club != null && !club.equals(team)) {
            brushOff(p, station, club);
            return;
        }
        List<Offer> choices = visible(offers, station, team, knowsSecret(p));
        if (choices.isEmpty() && !visible(offers, station, team, true).isEmpty()) {
            // Every offer here is secret: the NPC brushes the player off instead of an empty menu.
            var npc = NpcConfig.all().get(station);
            p.sendMessage(
                    Messages.apply(
                            game.settings().librarySecret.locked(),
                            "npc",
                            npc == null ? station : Messages.color(npc.name)));
            return;
        }
        if (merchants.contains(station)) {
            if (merchantOpen(game.playing(p), game.match.running())) openMerchant(p, station, choices);
            else p.sendMessage(Component.text("이번 경기의 참가자만 거래할 수 있습니다.", NamedTextColor.RED));
            return;
        }
        if (game.playing(p)) {
            for (Offer o : choices) if (startsAt(offers, o, station)) accept(p, o);
            Set<String> active = accepted(p);
            if (!choices.isEmpty() && choices.stream().noneMatch(o -> o.unlocked(active))) {
                p.sendMessage(Component.text(lockedText(choices.getFirst()), NamedTextColor.YELLOW));
                return;
            }
        }
        Inventory inv =
                PluginGui.create(
                        PluginGui.Type.FESTIVAL_QUEST,
                        Math.max(9, ((choices.size() + 8) / 9) * 9),
                        "필요한 재료 보기 · 다 모으면 누르기");
        Menu menu = new Menu(station, choices);
        render(p, inv, menu);
        p.openInventory(inv);
        open.put(p.getUniqueId(), menu);
        // Multi-row shops show only the selected recipe in chat.
        if (choices.size() <= 9) choices.forEach(o -> p.sendMessage(summary(o, station)));
        else p.sendMessage(Component.text("아이템에 커서를 올리면 재료가 보입니다. 재료를 모두 갖고 누르면 바로 교환합니다.", NamedTextColor.GRAY));
        if (!game.playing(p)) p.sendMessage(Component.text(notPlaying(), NamedTextColor.YELLOW));
    }

    /** Hands in {@code id} right away, for conversations whose choice already says what is given. */
    private void handIn(Player p, String station, String id) {
        if (!p.isOnline() || !nearby(p, station)) {
            p.sendMessage(TOO_FAR);
            return;
        }
        Offer offer = visible(offers, station, teamOf(p), knowsSecret(p)).stream()
                .filter(o -> o.id.equals(id) && o.station.equals(station) && o.lure == null).findFirst().orElse(null);
        if (offer == null) p.sendMessage(Component.text("지금은 할 수 없는 의뢰입니다.", NamedTextColor.RED));
        else if (!game.playing(p)) p.sendMessage(Component.text(notPlaying(), NamedTextColor.YELLOW));
        else if (!offer.unlocked(accepted(p))) p.sendMessage(Component.text(lockedText(offer), NamedTextColor.YELLOW));
        else submit(p, offer);
    }

    private static final String TOO_FAR = "NPC와 너무 멀거나 관전 중입니다. NPC 바로 옆에서 다시 말을 걸어 주세요.";

    /** "학생회장 김규원에게 먼저 의뢰를 받아야 합니다" */
    private String lockedText(Offer step) {
        String from = offers.stream().filter(o -> o.id.equals(step.after)).findFirst().orElseThrow().starter();
        return plainName(from) + "에게 먼저 의뢰를 받아야 합니다";
    }

    /** "가져올 것: 철 조각 10개 → 받는 것: 로지노 칩", with where to take it when that is another NPC. */
    private Component summary(Offer o, String station) {
        Component line = Component.text("가져올 것: ", NamedTextColor.GRAY);
        boolean first = true;
        for (var cost : new TreeMap<>(o.cost).entrySet()) {
            if (!first) line = line.append(Component.text(", ", NamedTextColor.GRAY));
            first = false;
            line = line.append(Component.text("", NamedTextColor.WHITE).append(display(cost.getKey())))
                    .append(Component.text(" " + cost.getValue() + "개", NamedTextColor.WHITE));
        }
        line = line.append(Component.text(" → 받는 것: ", NamedTextColor.GRAY)).append(display(o.result));
        if (o.amount > 1) line = line.append(Component.text(" " + o.amount + "개", NamedTextColor.WHITE));
        return o.station.equals(station)
                ? line
                : line.append(Component.text(" · 건넬 곳: ", NamedTextColor.GRAY)).append(stationName(o.station));
    }

    // ---------------------------------------------------------------- merchants

    private boolean mayTrade(Player p, String station) {
        return nearby(p, station)
                && merchantOpen(game.playing(p), game.match.running())
                && !visible(offers, station, teamOf(p), knowsSecret(p)).isEmpty();
    }

    /** The stacks that pay for {@code n} of {@code id}: one, or one for each kind of fish. */
    private static List<ItemStack> payments(String id, int n) {
        if (id.equals("FISH_BUCKET")) return FISH_BUCKETS.stream().map(m -> new ItemStack(m, n)).toList();
        if (!id.equals("WATER_BOTTLE")) return List.of(new ItemStack(Material.valueOf(id), n));
        ItemStack bottle = new ItemStack(Material.POTION, n);
        bottle.editMeta(PotionMeta.class, water -> water.setBasePotionType(PotionType.WATER));
        return List.of(bottle);
    }

    /** Every pair of stacks that pays for {@code o}. */
    private static List<List<ItemStack>> payments(Offer o) {
        List<List<ItemStack>> ways = List.of(List.of());
        for (var cost : o.cost.entrySet()) {
            List<List<ItemStack>> longer = new ArrayList<>();
            for (List<ItemStack> way : ways)
                for (ItemStack stack : payments(cost.getKey(), cost.getValue())) {
                    List<ItemStack> next = new ArrayList<>(way);
                    next.add(stack);
                    longer.add(next);
                }
            ways = longer;
        }
        return ways;
    }

    /** Why {@code p} cannot make the trade {@code o} now, or null. Trades without a limit are always open. */
    private String tradeBlock(Player p, Offer o) {
        if (o.limit.none()) return null;
        if (!game.playing(p)) return "경기 중에만 받을 수 있습니다";
        SchoolSupply.Check check = check(p, o);
        return check.allowed() ? null : reason(check, o.limit);
    }

    private void openMerchant(Player p, String station, List<Offer> choices) {
        List<MerchantRecipe> trades = new ArrayList<>();
        for (Offer o : choices) {
            ItemStack reward = CustomItems.create(o.result);
            reward.setAmount(o.amount);
            String block = tradeBlock(p, o);
            if (block != null)
                p.sendMessage(display(o.result).append(Component.text(" · " + block, NamedTextColor.RED)));
            // A trade that is not open yet is crossed out. One with a limit closes after a single use.
            int uses = block != null ? 0 : o.limit.none() ? Integer.MAX_VALUE : 1;
            for (List<ItemStack> way : payments(o)) {
                MerchantRecipe trade = new MerchantRecipe(reward, uses);
                trade.setExperienceReward(false);
                trade.setIgnoreDiscounts(true);
                way.forEach(trade::addIngredient);
                trades.add(trade);
            }
        }
        Merchant merchant = Bukkit.createMerchant(stationName(station));
        merchant.setRecipes(trades);
        if (p.openMerchant(merchant, true) != null) trading.put(p.getUniqueId(), station);
    }

    private static Map<String, Integer> tradeCost(MerchantRecipe trade) {
        Map<String, Integer> out = new HashMap<>();
        for (ItemStack item : trade.getIngredients())
            if (!item.isEmpty()) out.put(ingredientId(item), item.getAmount());
        return out;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void trade(io.papermc.paper.event.player.PlayerPurchaseEvent e) {
        Player p = e.getPlayer();
        String station = trading.get(p.getUniqueId());
        if (station == null) return;
        Offer o = !mayTrade(p, station) ? null
                : visible(offers, station, teamOf(p), knowsSecret(p)).stream()
                        .filter(x -> x.result.equals(CustomItems.getId(e.getTrade().getResult()))
                                && x.cost.equals(tradeCost(e.getTrade())))
                        .findFirst().orElse(null);
        if (o == null) {
            e.setCancelled(true);
            return;
        }
        // The window only compares materials, so it would also take a club item made of the same one.
        Set<String> paid = new HashSet<>();
        Inventory window = p.getOpenInventory().getTopInventory();
        for (int slot = 0; slot < 2; slot++) {
            ItemStack item = window.getItem(slot);
            if (item != null && !item.isEmpty()) paid.add(ingredientId(item));
        }
        String block = paid.equals(o.cost.keySet())
                ? tradeBlock(p, o)
                : "이름을 바꾸거나 마법을 부여한 것, RPG 아이템은 재료로 받지 않습니다";
        if (block != null) p.sendMessage(Component.text(block, NamedTextColor.RED));
        if (block != null || (!o.limit.none() && !saved(p, () -> record(p, o)))) {
            e.setCancelled(true);
            return;
        }
        if (!o.limit.none()) finish(p, o);
        else clearTracking(p, o);
        if (!o.returns.isEmpty())
            Bukkit.getScheduler().runTask(game.plugin, () ->
                    o.returns.forEach((id, n) -> p.give(new ItemStack(Material.valueOf(id), n))));
    }

    // ---------------------------------------------------------------- crafting grid

    private NamespacedKey craftKey(Offer o) {
        return new NamespacedKey(game.plugin, "quest_" + o.id.toLowerCase(Locale.ROOT));
    }

    private final Set<NamespacedKey> crafts = new HashSet<>();

    /**
     * The recipes only name materials, so changing a piece's name or picture never breaks them. {@link
     * #prepareCraft} checks which pieces they really are.
     */
    private void registerCrafts() {
        crafts.forEach(Bukkit::removeRecipe);
        crafts.clear();
        for (Offer o : offers) {
            if (!o.craft) continue;
            ShapelessRecipe recipe = new ShapelessRecipe(craftKey(o), CustomItems.create(o.result));
            o.cost.forEach((id, n) -> recipe.addIngredient(n, CustomItems.create(id).getType()));
            if (Bukkit.addRecipe(recipe, true)) crafts.add(recipe.getKey());
            else game.plugin.getLogger().warning("조합법을 등록하지 못했습니다: " + o.id);
        }
    }

    private boolean isCraft(Recipe recipe) {
        return recipe instanceof Keyed keyed && crafts.contains(keyed.getKey());
    }

    /** The craft offer whose ingredients are exactly {@code pieces} (null for an ordinary item), or null. */
    static Offer craftOf(List<Offer> offers, Collection<String> pieces) {
        Map<String, Integer> have = new HashMap<>();
        for (String id : pieces) have.merge(String.valueOf(id), 1, Integer::sum);
        return offers.stream().filter(o -> o.craft && o.cost.equals(have)).findFirst().orElse(null);
    }

    private Offer craftIn(CraftingInventory grid) {
        List<String> pieces = new ArrayList<>();
        for (ItemStack item : grid.getMatrix())
            if (item != null && !item.isEmpty()) pieces.add(CustomItems.getId(item));
        return craftOf(offers, pieces);
    }

    /** Why {@code p} cannot craft {@code o} now, or null. */
    private String craftBlock(Player p, Offer o) {
        if (!game.playing(p)) return "경기 중에만 만들 수 있습니다";
        if (!o.team.isEmpty() && !o.team.equals(game.match.team(p.getUniqueId()))) return o.team + " 부원만 만들 수 있습니다";
        if (o.secret && !knowsSecret(p)) return "아직 만들 수 없습니다";
        SchoolSupply.Check check = check(p, o);
        return check.allowed() ? null : reason(check, o.limit) + ". 그때 재료를 다시 올려 주세요";
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void prepareCraft(PrepareItemCraftEvent e) {
        if (!isCraft(e.getRecipe())) return;
        Offer o = craftIn(e.getInventory());
        if (o == null || !(e.getView().getPlayer() instanceof Player p)) {
            e.getInventory().setResult(null);
            return;
        }
        String block = craftBlock(p, o);
        e.getInventory().setResult(block == null ? CustomItems.create(o.result) : null);
        long now = System.currentTimeMillis();
        // The grid updates several times while the pieces go in.
        if (block != null && now - craftNotice.getOrDefault(p.getUniqueId(), 0L) > 3000) {
            craftNotice.put(p.getUniqueId(), now);
            p.sendMessage(Component.text(block, NamedTextColor.RED));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void craft(CraftItemEvent e) {
        if (!isCraft(e.getRecipe())) return;
        Player p = (Player) e.getWhoClicked();
        CraftingInventory grid = e.getInventory();
        Offer o = craftIn(grid);
        String block = o == null ? "재료를 확인하세요" : craftBlock(p, o);
        if (block != null) {
            e.setCancelled(true);
            p.sendMessage(Component.text(block, NamedTextColor.RED));
            return;
        }
        if (!e.isShiftClick()) {
            // A click that cannot take the result makes nothing, so it must not use up the limit.
            boolean takes = switch (e.getAction()) {
                case PICKUP_ALL, PICKUP_HALF, PICKUP_SOME, PICKUP_ONE -> e.getCursor().isEmpty();
                case HOTBAR_SWAP -> {
                    ItemStack there = e.getHotbarButton() < 0
                            ? p.getInventory().getItemInOffHand()
                            : p.getInventory().getItem(e.getHotbarButton());
                    yield there == null || there.isEmpty();
                }
                default -> false;
            };
            if (!takes || (!o.limit.none() && !saved(p, () -> record(p, o)))) {
                e.setCancelled(true);
                return;
            }
            finish(p, o);
            return;
        }
        // Shift-click would craft as many as the grid allows, past the limit. Make exactly one.
        e.setCancelled(true);
        ItemStack[] items = storage(p);
        if (!add(items, CustomItems.create(o.result))) {
            p.sendMessage(FULL);
            return;
        }
        if (!o.limit.none() && !saved(p, () -> record(p, o))) return;
        ItemStack[] matrix = grid.getMatrix();
        for (int i = 0; i < matrix.length; i++) {
            if (matrix[i] == null || matrix[i].isEmpty()) continue;
            matrix[i] = matrix[i].getAmount() > 1 ? matrix[i].asQuantity(matrix[i].getAmount() - 1) : null;
        }
        p.getInventory().setStorageContents(items);
        cachedStock.remove(p.getUniqueId());
        grid.setMatrix(matrix);
        finish(p, o);
        Bukkit.getScheduler().runTask(game.plugin, p::updateInventory);
    }

    /** A crafter block has no player, so no club and no limit to check. */
    @EventHandler(ignoreCancelled = true)
    public void autoCraft(org.bukkit.event.block.CrafterCraftEvent e) {
        if (isCraft(e.getRecipe())) e.setCancelled(true);
    }

    private void render(Player p, Inventory inv, Menu menu) {
        Map<String, Integer> stock = stockOf(p);
        Set<String> active = accepted(p);
        boolean playing = game.playing(p);
        for (int i = 0; i < menu.offers.size(); i++) {
            Offer o = menu.offers.get(i);
            boolean handsOutOnly = !o.station.equals(menu.station);
            ItemStack icon = CustomItems.create(o.result);
            icon.setAmount(Math.min(o.amount, icon.getMaxStackSize()));
            ItemMeta meta = icon.getItemMeta();
            List<Component> lore = new ArrayList<>();
            if (!o.title.isEmpty()) lore.add(Component.text("“" + o.title + "”", NamedTextColor.YELLOW));
            lore.add(Component.text(o.story));
            lore.add(Component.text("필요한 재료 (가진 수 / 필요한 수)", NamedTextColor.GRAY));
            o.cost.forEach((id, n) -> lore.add(amount(id, n, stock)));
            o.returns.forEach((id, n) -> lore.add(
                    Component.text("돌려받음: ", NamedTextColor.GRAY).append(display(id)).append(Component.text(" " + n))));
            boolean locked = !o.unlocked(active);
            if (locked) lore.add(Component.text(lockedText(o), NamedTextColor.YELLOW));
            if (!playing) {
                lore.add(Component.text("경기 중에 재료를 건넬 수 있습니다", NamedTextColor.YELLOW));
                meta.lore(lore);
                icon.setItemMeta(meta);
                inv.setItem(i, icon);
                continue;
            }
            if (locked) {
                meta.lore(lore);
                icon.setItemMeta(meta);
                inv.setItem(i, icon);
                continue;
            }
            SchoolSupply.Check check = check(p, o);
            String limit = limitLine(o.limit, check);
            if (limit != null) lore.add(Component.text(limit, NamedTextColor.GRAY));
            boolean ready = affords(o, stock);
            String action;
            NamedTextColor color;
            if (handsOutOnly && check.allowed()) {
                action = (active.contains(o.id) ? "수락한 의뢰 · 건넬 곳: " : "눌러서 의뢰 수락 · 건넬 곳: ") + plainName(o.station);
                color = NamedTextColor.AQUA;
            } else if (o.lure != null && unclaimed(p, o)) {
                action = "이미 재료를 냈습니다 · " + potText(o);
                color = NamedTextColor.GREEN;
            } else if (!check.allowed()) {
                action = reason(check, o.limit);
                color = NamedTextColor.RED;
            } else if (ready && o.lure != null) {
                action = "재료가 모였습니다 · " + potText(o);
                color = NamedTextColor.GREEN;
            } else if (ready) {
                action = "눌러서 제출하고 보상 받기";
                color = NamedTextColor.GREEN;
            } else {
                action = isStep(o)
                        ? "재료를 모아 다시 오세요"
                        : active.contains(o.id) || !o.team.isEmpty() ? "받은 의뢰 · /퀘스트로 확인" : "눌러서 의뢰 수락";
                color = NamedTextColor.AQUA;
            }
            lore.add(Component.text(action, color));
            meta.lore(lore);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }
    }

    @EventHandler
    public void drag(InventoryDragEvent e) {
        if (PluginGui.is(e, PluginGui.Type.FESTIVAL_QUEST)) e.setCancelled(true);
    }

    @EventHandler
    public void close(InventoryCloseEvent e) {
        if (PluginGui.is(e, PluginGui.Type.FESTIVAL_QUEST))
            open.remove(e.getPlayer().getUniqueId());
        if (e.getInventory().getType() == InventoryType.MERCHANT)
            trading.remove(e.getPlayer().getUniqueId());
    }

    @EventHandler
    public void click(InventoryClickEvent e) {
        if (!PluginGui.is(e, PluginGui.Type.FESTIVAL_QUEST)) return;
        e.setCancelled(true);
        Player p = (Player) e.getWhoClicked();
        Menu menu = open.get(p.getUniqueId());
        int slot = e.getRawSlot();
        if (menu == null || !nearby(p, menu.station)) {
            p.closeInventory();
            return;
        }
        if (slot < 0 || slot >= menu.offers.size() || !(e.isLeftClick() || e.isRightClick()))
            return;
        Offer offer = menu.offers.get(slot);
        if (offer.secret && !knowsSecret(p)) {
            p.closeInventory();
            return;
        }
        if (menu.offers.size() > 9) p.sendMessage(summary(offer, menu.station));
        if (!game.playing(p)) {
            p.sendMessage(Component.text(notPlaying(), NamedTextColor.YELLOW));
            render(p, e.getView().getTopInventory(), menu);
            return;
        }
        if (!offer.unlocked(accepted(p))) {
            p.sendMessage(Component.text(lockedText(offer), NamedTextColor.YELLOW));
            return;
        }
        if (!offer.station.equals(menu.station)) {
            if (!accept(p, offer)) p.sendMessage("이미 받은 의뢰입니다. /퀘스트에서 진행 상황을 볼 수 있습니다.");
            render(p, e.getView().getTopInventory(), menu);
            return;
        }
        if (offer.lure != null) {
            // Paid for and picked up elsewhere in the school; the NPC only explains the quest.
            accept(p, offer);
            p.sendMessage(Component.text(potText(offer), NamedTextColor.AQUA));
            render(p, e.getView().getTopInventory(), menu);
            return;
        }
        submit(p, offer);
        render(p, e.getView().getTopInventory(), menu);
    }

    /** Takes the cost and gives the reward, or tells {@code p} why not and changes nothing. */
    private void submit(Player p, Offer offer) {
        ItemStack[] items = storage(p);
        if (!pay(p, offer, items)) return;
        ItemStack reward = CustomItems.create(offer.result);
        reward.setAmount(offer.amount);
        boolean fits = add(items, reward);
        for (var back : offer.returns.entrySet())
            fits &= add(items, new ItemStack(Material.valueOf(back.getKey()), back.getValue()));
        if (!fits) {
            p.sendMessage(FULL);
            return;
        }
        // Count it before the exchange: if the count cannot be saved, nothing changes hands.
        if (!offer.limit.none() && !saved(p, () -> record(p, offer))) return;
        p.getInventory().setStorageContents(items);
        cachedStock.remove(p.getUniqueId());
        finish(p, offer);
    }

    private static final String FULL = "보상을 받을 인벤토리 칸을 비워 주세요.";

    private static ItemStack[] storage(Player p) {
        ItemStack[] items = p.getInventory().getStorageContents();
        for (int i = 0; i < items.length; i++) if (items[i] != null) items[i] = items[i].clone();
        return items;
    }

    /**
     * Takes the cost out of {@code items}, a copy of the player's storage. When something is missing
     * the quest is accepted instead, and when a limit blocks it the reason is shown; both return false.
     */
    private boolean pay(Player p, Offer offer, ItemStack[] items) {
        SchoolSupply.Check limit = check(p, offer);
        for (var cost : offer.cost.entrySet()) {
            int remaining = cost.getValue();
            // From the back, so tools in the hotbar are the last to go.
            for (int i = items.length - 1; i >= 0 && remaining > 0; i--) {
                ItemStack item = items[i];
                if (!cost.getKey().equals(ingredientId(item))) continue;
                int take = Math.min(remaining, item.getAmount());
                remaining -= take;
                if (take == item.getAmount()) items[i] = null;
                else item.setAmount(item.getAmount() - take);
            }
            if (remaining > 0) {
                if (isStep(offer) || !accept(p, offer)) p.sendMessage(amount(cost.getKey(), cost.getValue(), stockOf(p)));
                if (!limit.allowed()) p.sendMessage(Component.text(reason(limit, offer.limit), NamedTextColor.RED));
                return false;
            }
        }
        // The materials stay with the player until the quest can be completed.
        if (!limit.allowed()) p.sendMessage(Component.text(reason(limit, offer.limit), NamedTextColor.RED));
        return limit.allowed();
    }

    /** Puts all of {@code reward} into {@code items}; false when there is no room for all of it. */
    private static boolean add(ItemStack[] items, ItemStack reward) {
        int left = reward.getAmount(), max = reward.getMaxStackSize();
        for (int i = 0; i < items.length && left > 0; i++) {
            if (items[i] != null && !items[i].isSimilar(reward)) continue;
            int have = items[i] == null ? 0 : items[i].getAmount();
            int put = Math.min(left, max - have);
            if (put <= 0) continue;
            if (items[i] == null) items[i] = reward.clone();
            items[i].setAmount(have + put);
            left -= put;
        }
        return left == 0;
    }

    /** Adds the quest to /퀘스트. Returns false when it was already there. */
    private boolean accept(Player p, Offer offer) {
        if (offer.assignedTo(game.match.team(p.getUniqueId()))) return false;
        Set<String> active = new LinkedHashSet<>(accepted(p));
        if (!active.add(offer.id)) return false;
        saveAccepted(p, active);
        p.sendMessage(Component.text("의뢰 수락 · ").append(name(offer)));
        p.sendMessage("필요한 것을 모아 돌아오세요. /퀘스트에서 진행 상황을 볼 수 있습니다.");
        return true;
    }

    private void clearTracking(Player p, Offer offer) {
        Tracking t = tracking.get(p.getUniqueId());
        if (t != null && t.quest.id.equals(offer.id)) tracking.remove(p.getUniqueId());
    }

    private void finish(Player p, Offer offer) {
        clearTracking(p, offer);
        Set<String> active = new LinkedHashSet<>(accepted(p));
        if (active.remove(offer.id)) saveAccepted(p, active);
        p.sendMessage(Component.text("의뢰 완료 · ").append(name(offer)));
        if (game.settings().legendary.contains(offer.result)) {
            // The secret legend keeps its name even when it is gone.
            Component item = offer.secret ? Component.text("숨겨진 전설 아이템") : display(offer.result);
            Bukkit.broadcast(Component.text("[전설] " + game.match.team(p.getUniqueId()) + " " + p.getName() + "님이 ", NamedTextColor.GOLD)
                    .append(item)
                    .append(Component.text(
                            offer.limit.perMatch() == 1
                                    ? "을(를) 손에 넣었습니다! 이제 아무도 얻을 수 없습니다."
                                    : "을(를) 손에 넣었습니다!",
                            NamedTextColor.GOLD)));
            for (Player q : Bukkit.getOnlinePlayers())
                q.playSound(q.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }
    }

    private void record(Player p, Offer offer) {
        game.supply.record(offer.id, game.match.team(p.getUniqueId()), p.getUniqueId(), System.currentTimeMillis());
    }

    private boolean saved(Player p, Runnable change) {
        try {
            change.run();
            return true;
        } catch (IllegalStateException failed) {
            game.plugin.getLogger().warning("학교 의뢰 기록을 저장하지 못해 교환을 취소했습니다: " + failed.getMessage());
            p.sendMessage(Component.text("지금은 의뢰를 처리할 수 없습니다. 운영진에게 알려 주세요.", NamedTextColor.RED));
            return false;
        }
    }

    // ---------------------------------------------------------------- lure scenes

    private static String potText(Offer offer) {
        var pot = offer.lure.pot();
        return "냄비를 우클릭하세요 (X " + pot.x() + ", Z " + pot.z() + ")";
    }

    private boolean unclaimed(Player p, Offer offer) {
        return game.supply.unclaimed(game.match.team(p.getUniqueId()), offer.id) > 0;
    }

    /** The quest whose pot or desk is this block, or null. */
    private Offer lureAt(Block b) {
        for (Offer o : offers) if (o.lure != null && (o.lure.pot().at(b) || o.lure.desk().at(b))) return o;
        return null;
    }

    boolean isSceneBlock(Block b) {
        return lureAt(b) != null;
    }

    /** Right-click on a scene's pot or desk. */
    void useScene(Player p, Block b) {
        Offer offer = lureAt(b);
        String team = game.match.team(p.getUniqueId());
        if (!game.playing(p) || (!offer.team.isEmpty() && !offer.team.equals(team)) || (offer.secret && !knowsSecret(p))) {
            p.sendMessage("경기에 참가해 의뢰를 받은 동아리만 쓸 수 있습니다.");
            return;
        }
        if (offer.lure.pot().at(b)) cook(p, team, offer);
        else takeFromDesk(p, team, offer);
    }

    private void cook(Player p, String team, Offer offer) {
        if (scene.active(team, offer)) {
            p.sendMessage(unclaimed(p, offer) ? "이미 유인하고 있습니다. 비어 있는 자리로 가세요!" : "아직 자리로 돌아가는 중입니다. 잠시 뒤에 다시 끓이세요.");
            return;
        }
        if (!NpcConfig.all().containsKey(offer.station)) {
            p.sendMessage("지금은 유인할 수 없습니다. 운영진에게 알려 주세요.");
            return;
        }
        // Already paid, but the NPC came back before anyone took the reward: try again for free.
        if (!unclaimed(p, offer)) {
            ItemStack[] items = storage(p);
            if (!pay(p, offer, items) || !saved(p, () -> record(p, offer))) return;
            p.getInventory().setStorageContents(items);
            cachedStock.remove(p.getUniqueId());
            // A teammate may be the one who takes the reward, so the payer's part ends here.
            Set<String> active = new LinkedHashSet<>(accepted(p));
            if (active.remove(offer.id)) saveAccepted(p, active);
        }
        scene.start(team, offer);
    }

    private void takeFromDesk(Player p, String team, Offer offer) {
        if (scene.active(team, offer) && !unclaimed(p, offer)) {
            p.sendMessage("이미 우리 팀이 가져갔습니다.");
            return;
        }
        if (!scene.active(team, offer)) {
            p.sendMessage(Messages.color(offer.lure.guarded()));
            return;
        }
        if (!scene.unguarded(team, offer)) {
            p.sendMessage("아직 가까이 있습니다. 멀어질 때까지 기다리세요.");
            return;
        }
        ItemStack[] items = storage(p);
        if (!add(items, CustomItems.create(offer.result))) {
            p.sendMessage(FULL);
            return;
        }
        if (!saved(p, () -> game.supply.claim(offer.id, team))) return;
        p.getInventory().setStorageContents(items);
        cachedStock.remove(p.getUniqueId());
        finish(p, offer);
        scene.taken(team, offer);
        scene.tell(team, "&a" + p.getName() + "님이 들키지 않고 가져왔습니다!", Sound.ENTITY_PLAYER_LEVELUP);
    }

    /** Puts a pot and a desk where a scene has only air. Blocks the builders placed stay as they are. */
    void installScenes(World world) {
        for (Offer o : offers) {
            if (o.lure == null) continue;
            Block pot = o.lure.pot().block(world), desk = o.lure.desk().block(world);
            if (pot.getType().isAir()) pot.setType(Material.CAULDRON);
            if (desk.getType().isAir()) desk.setType(Material.BOOKSHELF);
        }
    }

    /** Scene blocks that are missing from the map, as "x y z"; their quests cannot be finished. */
    List<String> missingSceneBlocks(World world) {
        List<String> out = new ArrayList<>();
        for (Offer o : offers)
            if (o.lure != null)
                for (var at : List.of(o.lure.pot(), o.lure.desk()))
                    if (at.block(world).getType().isAir()) out.add(at.x() + " " + at.y() + " " + at.z());
        return out;
    }

    /** Ends running scenes and shows every NPC again. */
    public void clearScenes() {
        scene.clear();
    }

    @EventHandler
    public void quit(org.bukkit.event.player.PlayerQuitEvent e) {
        UUID uuid = e.getPlayer().getUniqueId();
        open.remove(uuid);
        trading.remove(uuid);
        handedOut.remove(uuid);
        craftNotice.remove(uuid);
        tracking.remove(uuid);
        cachedStock.remove(uuid);
        cachedAccepted.remove(uuid);
    }
}
