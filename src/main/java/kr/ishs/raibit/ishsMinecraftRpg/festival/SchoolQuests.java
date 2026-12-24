package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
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
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.*;

/** School NPCs open these repeatable delivery quests from their BetonQuest conversations. */
public final class SchoolQuests implements CommandExecutor, Listener {
    /**
     * {@code limit} says how often a team or player may complete it in one round. {@code secret}
     * offers stay hidden until the player learns the library secret. {@code lure} is null for a plain
     * trade at the NPC.
     */
    record Offer(
            String station,
            String team,
            String result,
            String story,
            Map<String, Integer> cost,
            SchoolSupply.Limit limit,
            boolean secret,
            Lure lure) {}

    private record Menu(String station, List<Offer> offers) {}

    private final FestivalGame game;
    private final NamespacedKey acceptedQuests;
    private final NamespacedKey librarySecret;
    private final Map<UUID, Menu> open = new HashMap<>();
    private List<Offer> offers = List.of();
    private final LureScene scene;
    /** School special resources, each with the NPC station that makes it. */
    private Map<String, String> special = Map.of();
    /** Round seconds at the previous tick, to announce each quest opening once; -1 when unknown. */
    private long lastElapsed = -1;

    SchoolQuests(FestivalGame game) {
        this.game = game;
        scene = new LureScene(game);
        acceptedQuests = new NamespacedKey(game.plugin, "school_quest_offers");
        librarySecret = new NamespacedKey(game.plugin, "library_secret");
    }

    public void load(
            FileConfiguration config, Set<String> itemIds, Set<String> stationIds, FestivalSettings settings) {
        List<Offer> next = parse(config, itemIds, stationIds);
        checkLures(next, settings);
        special = specialResources(config, next, itemIds);
        scene.clear();
        offers = next;
        for (UUID id : List.copyOf(open.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.closeInventory();
        }
        open.clear();
    }

    /** Scene blocks must be inside the school, and each block can only mean one thing. */
    static void checkLures(List<Offer> offers, FestivalSettings settings) {
        Set<FestivalSettings.Point> used = new HashSet<>(List.of(settings.portal, settings.library));
        for (Offer o : offers) {
            if (o.lure == null) continue;
            for (var p : List.of(o.lure.pot(), o.lure.desk()))
                if (!settings.school.contains(p.x(), p.z()) || !used.add(p))
                    throw new IllegalArgumentException(
                            "quests." + o.result + ".lure 의 pot 과 desk 는 학교 안에서 포털, 독서대, 다른 장면과 겹치지 않는 자리여야 합니다");
        }
    }

    static List<Offer> parse(ConfigurationSection config, Set<String> itemIds, Set<String> stationIds) {
        List<Offer> next = new ArrayList<>();
        ConfigurationSection all = config.getConfigurationSection("quests");
        if (all == null)
            throw new IllegalArgumentException("festival-quests.yml의 quests 항목을 확인하세요");
        for (String result : all.getKeys(false)) {
            ConfigurationSection s = all.getConfigurationSection(result);
            if (s == null) throw new IllegalArgumentException("의뢰 항목을 확인하세요: " + result);
            String station = s.getString("npc", "");
            String team = s.getString("team", "");
            if (!stationIds.contains(station)
                    || (!team.isEmpty() && !FestivalMatch.TEAMS.contains(team)))
                throw new IllegalArgumentException("의뢰 NPC와 참가 팀을 확인하세요: " + result);
            if (!itemIds.contains(result))
                throw new IllegalArgumentException("보상 아이템 누락 " + result);
            Map<String, Integer> cost = new LinkedHashMap<>();
            ConfigurationSection ingredients = s.getConfigurationSection("cost");
            if (ingredients == null)
                throw new IllegalArgumentException("의뢰 재료 목록이 없습니다: " + result);
            for (String id : ingredients.getKeys(false)) {
                int n = ingredients.getInt(id);
                if (n < 1 || (Material.getMaterial(id) == null && !itemIds.contains(id)))
                    throw new IllegalArgumentException("의뢰 재료 오류 " + id);
                cost.put(id, n);
            }
            if (cost.isEmpty()) throw new IllegalArgumentException("의뢰 재료 누락 " + result);
            Object secret = s.get("secret", false);
            if (!(secret instanceof Boolean))
                throw new IllegalArgumentException("의뢰의 secret 은 true 또는 false 여야 합니다: " + result);
            next.add(new Offer(station, team, result, s.getString("story", ""), cost,
                    SchoolSupply.Limit.read(s, result), (Boolean) secret, Lure.read(s, result)));
        }
        Set<String> secretResults = new HashSet<>();
        for (Offer offer : next) if (offer.secret) secretResults.add(offer.result);
        for (Offer offer : next) {
            // The menu lists every ingredient by name, so a public recipe would give a secret away.
            if (!offer.secret && !Collections.disjoint(offer.cost.keySet(), secretResults))
                throw new IllegalArgumentException(
                        "비밀 의뢰의 보상을 재료로 쓰는 의뢰도 secret: true 여야 합니다: " + offer.result);
        }
        for (String team : FestivalMatch.TEAMS) {
            Map<String, Integer> slots = new HashMap<>();
            for (Offer offer : next) {
                if ((offer.team.isEmpty() || offer.team.equals(team))
                        && slots.merge(offer.station, 1, Integer::sum) > 54)
                    throw new IllegalArgumentException(
                            "학교 의뢰 창의 54칸을 초과했습니다: " + offer.station + " / " + team);
            }
        }
        return List.copyOf(next);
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
        Map<String, PacingModel.Recipe> out = new HashMap<>();
        for (Offer o : offers) out.put(o.result, new PacingModel.Recipe(o.team, o.cost, o.limit));
        return out;
    }

    Collection<String> specialIds() {
        return special.keySet();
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
                                o.station.equals(station)
                                        && (o.team.isEmpty() || o.team.equals(team))
                                        && (knowsSecret || !o.secret))
                .toList();
    }

    /** Everyone knows the secret when festival.yml has no {@code library-secret}. */
    boolean knowsSecret(Player p) {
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
        return knew;
    }

    private boolean nearby(Player p, String station) {
        NpcConfig.Npc npc = NpcConfig.all().get(station);
        if (npc == null || !game.playing(p) || !game.atSchool(p.getLocation())) return false;
        return p.getLocation()
                        .distanceSquared(
                                new Location(FestivalGame.mainWorld(), npc.x, npc.y, npc.z))
                <= 49;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof ConsoleCommandSender) || args.length != 2) return true;
        Player p = BedrockSupport.findOnline(args[0]);
        if (p != null) Bukkit.getScheduler().runTaskLater(game.plugin, () -> show(p, args[1]), 2L);
        return true;
    }

    private static Component display(String id) {
        Material material = Material.getMaterial(id);
        if (material != null) return Component.translatable(material.translationKey());
        ItemStack item = CustomItems.create(id);
        Component name = item == null ? null : item.getItemMeta().displayName();
        return name == null ? Component.text(id) : name;
    }

    private static Component stationName(String station) {
        var npc = NpcConfig.all().get(station);
        return LegacyComponentSerializer.legacySection()
                .deserialize(npc == null ? station : Messages.color(npc.name));
    }

    private Set<String> accepted(Player p) {
        return new LinkedHashSet<>(
                p.getPersistentDataContainer()
                        .getOrDefault(
                                acceptedQuests, PersistentDataType.LIST.strings(), List.of()));
    }

    /** A new round starts without the quests accepted in the last one. */
    void forgetAccepted(Player p) {
        p.getPersistentDataContainer().remove(acceptedQuests);
    }

    private void saveAccepted(Player p, Set<String> ids) {
        if (ids.isEmpty()) p.getPersistentDataContainer().remove(acceptedQuests);
        else
            p.getPersistentDataContainer()
                    .set(acceptedQuests, PersistentDataType.LIST.strings(), List.copyOf(ids));
    }

    private static String ingredientId(ItemStack item) {
        if (item == null || item.getType().isAir()) return null;
        String custom = CustomItems.getId(item);
        if (custom != null || item.hasItemMeta()) return custom;
        return item.getType().name();
    }

    private static Map<String, Integer> countIngredients(Player p) {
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
        String station = special.get(id);
        if (station == null) return line;
        return line.append(Component.text(" · 학교 ", NamedTextColor.GRAY)).append(stationName(station));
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
            case TEAM_CAP -> "이번 경기에 우리 팀이 받을 수 있는 " + limit.perTeam() + "번을 모두 받았습니다";
            case PLAYER_CAP -> "이번 경기에 한 사람이 받을 수 있는 " + limit.perPlayer() + "번을 모두 받았습니다";
        };
    }

    /** "우리 팀 2/6 · 3분마다 하나 · 나 1/2", or null for a quest without limits. */
    static String limitLine(SchoolSupply.Limit limit, SchoolSupply.Check check) {
        if (limit.none()) return null;
        List<String> parts = new ArrayList<>();
        if (limit.perTeam() > 0) parts.add("우리 팀 " + check.teamUsed() + "/" + limit.perTeam());
        if (limit.teamCooldownSeconds() > 0)
            parts.add(limit.teamCooldownSeconds() % 60 == 0
                    ? limit.teamCooldownSeconds() / 60 + "분마다 하나"
                    : limit.teamCooldownSeconds() + "초마다 하나");
        if (limit.perPlayer() > 0) parts.add("나 " + check.playerUsed() + "/" + limit.perPlayer());
        if (limit.opensAtMinute() > 0) parts.add("경기 " + limit.opensAtMinute() + "분부터");
        return String.join(" · ", parts);
    }

    private SchoolSupply.Check check(Player p, Offer offer) {
        return game.supply.check(
                offer.result, offer.limit, game.match.team(p.getUniqueId()), p.getUniqueId(), System.currentTimeMillis());
    }

    public boolean showProgress(Player p) {
        Set<String> active = accepted(p);
        if (active.isEmpty() || !game.playing(p)) return false;
        Map<String, Integer> stock = countIngredients(p);
        boolean shown = false;
        boolean knowsSecret = knowsSecret(p);
        for (Offer offer : offers) {
            if (!active.contains(offer.result)
                    || (offer.secret && !knowsSecret)
                    || !(offer.team.isEmpty()
                            || offer.team.equals(game.match.team(p.getUniqueId())))) continue;
            p.sendMessage(display(offer.result).append(Component.text(" · ")).append(stationName(offer.station)));
            offer.cost.forEach(
                    (id, n) -> p.sendMessage(Component.text("  ").append(amount(id, n, stock))));
            SchoolSupply.Check check = check(p, offer);
            if (offer.lure != null) p.sendMessage(Component.text("  " + potText(offer), NamedTextColor.AQUA));
            if (!check.allowed())
                p.sendMessage(Component.text("  " + reason(check, offer.limit), NamedTextColor.RED));
            shown = true;
        }
        return shown;
    }

    /**
     * Where each school special resource comes from, and how many the player's team has left this
     * round. Shown in /퀘스트 during a round. Returns whether anything was shown.
     */
    public boolean showSupplyGuide(Player p) {
        if (special.isEmpty() || !game.playing(p)) return false;
        p.sendMessage(Component.text("학교 특수 자원 · 야생 재료를 학교 NPC에게 가져가면 만들어 줍니다", NamedTextColor.GOLD));
        for (var e : special.entrySet()) {
            Offer offer = offers.stream().filter(o -> o.result.equals(e.getKey())).findFirst().orElse(null);
            if (offer == null) continue;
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
        long elapsed = game.match.running() ? game.supply.elapsedSeconds(now) : -1;
        long before = lastElapsed;
        lastElapsed = elapsed;
        if (before < 0 || elapsed < 0) return;
        Set<String> legendary = game.settings().legendary;
        Set<String> pieces = new HashSet<>();
        for (Offer o : offers) if (legendary.contains(o.result)) pieces.addAll(o.cost.keySet());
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

    private void show(Player p, String station) {
        if (!p.isOnline() || !nearby(p, station)) {
            p.sendMessage("경기에 참가한 뒤 학교 NPC 옆에서 의뢰를 이용하세요.");
            return;
        }
        String team = game.match.team(p.getUniqueId());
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
        Inventory inv =
                PluginGui.create(
                        PluginGui.Type.FESTIVAL_QUEST,
                        Math.max(9, ((choices.size() + 8) / 9) * 9),
                        "학교 의뢰 · 재료를 건네기");
        Menu menu = new Menu(station, choices);
        render(p, inv, menu);
        p.openInventory(inv);
        open.put(p.getUniqueId(), menu);
    }

    private void render(Player p, Inventory inv, Menu menu) {
        Map<String, Integer> stock = countIngredients(p);
        Set<String> active = accepted(p);
        for (int i = 0; i < menu.offers.size(); i++) {
            Offer o = menu.offers.get(i);
            ItemStack icon = CustomItems.create(o.result);
            ItemMeta meta = icon.getItemMeta();
            List<Component> lore = new ArrayList<>();
            lore.add(Component.text(o.story));
            o.cost.forEach((id, n) -> lore.add(amount(id, n, stock)));
            SchoolSupply.Check check = check(p, o);
            String limit = limitLine(o.limit, check);
            if (limit != null) lore.add(Component.text(limit, NamedTextColor.GRAY));
            boolean ready =
                    o.cost.entrySet().stream()
                            .allMatch(c -> stock.getOrDefault(c.getKey(), 0) >= c.getValue());
            String action;
            NamedTextColor color;
            if (o.lure != null && unclaimed(p, o)) {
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
                action = active.contains(o.result) ? "수락한 의뢰 · /퀘스트로 확인" : "눌러서 의뢰 수락";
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
        if (offer.lure != null) {
            // Paid for and picked up elsewhere in the school; the NPC only explains the quest.
            accept(p, offer);
            p.sendMessage(Component.text(potText(offer), NamedTextColor.AQUA));
            render(p, e.getView().getTopInventory(), menu);
            return;
        }
        ItemStack[] items = storage(p);
        if (!pay(p, offer, items)) {
            render(p, e.getView().getTopInventory(), menu);
            return;
        }
        if (!add(items, CustomItems.create(offer.result))) {
            p.sendMessage(FULL);
            return;
        }
        // Count it before the exchange: if the count cannot be saved, nothing changes hands.
        if (!offer.limit.none() && !saved(p, () -> record(p, offer))) return;
        p.getInventory().setStorageContents(items);
        finish(p, offer);
        render(p, e.getView().getTopInventory(), menu);
    }

    private static final String FULL = "보상을 받을 인벤토리 한 칸을 비워 주세요.";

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
            for (int i = 0; i < items.length && remaining > 0; i++) {
                ItemStack item = items[i];
                if (!cost.getKey().equals(ingredientId(item))) continue;
                int take = Math.min(remaining, item.getAmount());
                remaining -= take;
                if (take == item.getAmount()) items[i] = null;
                else item.setAmount(item.getAmount() - take);
            }
            if (remaining > 0) {
                if (!accept(p, offer)) p.sendMessage(amount(cost.getKey(), cost.getValue(), countIngredients(p)));
                if (!limit.allowed()) p.sendMessage(Component.text(reason(limit, offer.limit), NamedTextColor.RED));
                return false;
            }
        }
        // The materials stay with the player until the quest can be completed.
        if (!limit.allowed()) p.sendMessage(Component.text(reason(limit, offer.limit), NamedTextColor.RED));
        return limit.allowed();
    }

    /** Puts one {@code reward} into {@code items}; false when there is no room. */
    private static boolean add(ItemStack[] items, ItemStack reward) {
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null) items[i] = reward;
            else if (items[i].isSimilar(reward) && items[i].getAmount() < reward.getMaxStackSize())
                items[i].setAmount(items[i].getAmount() + 1);
            else continue;
            return true;
        }
        return false;
    }

    /** Adds the quest to /퀘스트. Returns false when it was already there. */
    private boolean accept(Player p, Offer offer) {
        Set<String> active = accepted(p);
        if (!active.add(offer.result)) return false;
        saveAccepted(p, active);
        p.sendMessage(Component.text("의뢰 수락 · ").append(display(offer.result)));
        p.sendMessage("야생에서 재료를 모아 돌아오세요. /퀘스트에서 진행 상황을 볼 수 있습니다.");
        return true;
    }

    private void finish(Player p, Offer offer) {
        Set<String> active = accepted(p);
        if (active.remove(offer.result)) saveAccepted(p, active);
        p.sendMessage(Component.text("의뢰 완료 · ").append(display(offer.result)));
    }

    private void record(Player p, Offer offer) {
        game.supply.record(offer.result, game.match.team(p.getUniqueId()), p.getUniqueId(), System.currentTimeMillis());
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
        return game.supply.unclaimed(game.match.team(p.getUniqueId()), offer.result) > 0;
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
            // A teammate may be the one who takes the reward, so the payer's part ends here.
            Set<String> active = accepted(p);
            if (active.remove(offer.result)) saveAccepted(p, active);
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
        if (!saved(p, () -> game.supply.claim(offer.result, team))) return;
        p.getInventory().setStorageContents(items);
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
}
