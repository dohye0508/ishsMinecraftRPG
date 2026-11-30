package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import net.kyori.adventure.title.Title;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;

import java.time.Duration;
import java.util.*;

/** School NPCs open these repeatable delivery quests from their BetonQuest conversations. */
public final class SchoolQuests implements CommandExecutor, Listener {
    /** {@code secret} offers stay hidden until the player learns the library secret. */
    record Offer(
            String station,
            String team,
            String result,
            String story,
            Map<String, Integer> cost,
            boolean secret) {}

    private record Menu(String station, List<Offer> offers) {}

    private final FestivalGame game;
    private final NamespacedKey acceptedQuests;
    private final NamespacedKey librarySecret;
    private final Map<UUID, Menu> open = new HashMap<>();
    private List<Offer> offers = List.of();

    SchoolQuests(FestivalGame game) {
        this.game = game;
        acceptedQuests = new NamespacedKey(game.plugin, "school_quest_offers");
        librarySecret = new NamespacedKey(game.plugin, "library_secret");
    }

    public void load(FileConfiguration config, Set<String> itemIds, Set<String> stationIds) {
        offers = parse(config, itemIds, stationIds);
        for (UUID id : List.copyOf(open.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.closeInventory();
        }
        open.clear();
    }

    static List<Offer> parse(
            ConfigurationSection config, Set<String> itemIds, Set<String> stationIds) {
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
            next.add(new Offer(station, team, result, s.getString("story", ""), cost, (Boolean) secret));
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
                || p.getPersistentDataContainer().has(librarySecret, PersistentDataType.BYTE);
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
        boolean first = !data.has(librarySecret, PersistentDataType.BYTE);
        if (first) {
            if (secret.consume()) {
                hand.setAmount(hand.getAmount() - 1);
                p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
            }
            data.set(librarySecret, PersistentDataType.BYTE, (byte) 1);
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
        if (!data.has(librarySecret, PersistentDataType.BYTE)) return false;
        data.remove(librarySecret);
        return true;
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
        Player p = Bukkit.getPlayerExact(args[0]);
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

    private Set<String> accepted(Player p) {
        return new LinkedHashSet<>(
                p.getPersistentDataContainer()
                        .getOrDefault(
                                acceptedQuests, PersistentDataType.LIST.strings(), List.of()));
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

    private static Component amount(String id, int needed, Map<String, Integer> stock) {
        int have = stock.getOrDefault(id, 0);
        return display(id)
                .append(
                        Component.text(
                                "  " + have + " / " + needed,
                                have >= needed ? NamedTextColor.GREEN : NamedTextColor.YELLOW));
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
            var npc = NpcConfig.all().get(offer.station);
            Component station =
                    LegacyComponentSerializer.legacySection()
                            .deserialize(npc == null ? offer.station : Messages.color(npc.name));
            p.sendMessage(display(offer.result).append(Component.text(" · ")).append(station));
            offer.cost.forEach(
                    (id, n) -> p.sendMessage(Component.text("  ").append(amount(id, n, stock))));
            shown = true;
        }
        return shown;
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
            boolean ready =
                    o.cost.entrySet().stream()
                            .allMatch(c -> stock.getOrDefault(c.getKey(), 0) >= c.getValue());
            String action;
            if (ready) action = "눌러서 제출하고 보상 받기";
            else if (active.contains(o.result)) action = "수락한 의뢰 · /퀘스트로 확인";
            else action = "눌러서 의뢰 수락";
            lore.add(Component.text(action, ready ? NamedTextColor.GREEN : NamedTextColor.AQUA));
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
        ItemStack[] items = p.getInventory().getStorageContents();
        for (int i = 0; i < items.length; i++) if (items[i] != null) items[i] = items[i].clone();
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
                Set<String> active = accepted(p);
                if (active.add(offer.result)) {
                    saveAccepted(p, active);
                    p.sendMessage(Component.text("의뢰 수락 · ").append(display(offer.result)));
                    p.sendMessage("야생에서 재료를 모아 돌아오세요. /퀘스트에서 진행 상황을 볼 수 있습니다.");
                } else p.sendMessage(amount(cost.getKey(), cost.getValue(), countIngredients(p)));
                render(p, e.getView().getTopInventory(), menu);
                return;
            }
        }
        ItemStack reward = CustomItems.create(offer.result);
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null) items[i] = reward;
            else if (items[i].isSimilar(reward) && items[i].getAmount() < reward.getMaxStackSize())
                items[i].setAmount(items[i].getAmount() + 1);
            else continue;
            p.getInventory().setStorageContents(items);
            Set<String> active = accepted(p);
            if (active.remove(offer.result)) saveAccepted(p, active);
            p.sendMessage(Component.text("의뢰 완료 · ").append(display(offer.result)));
            render(p, e.getView().getTopInventory(), menu);
            return;
        }
        p.sendMessage("보상을 받을 인벤토리 한 칸을 비워 주세요.");
    }
}
