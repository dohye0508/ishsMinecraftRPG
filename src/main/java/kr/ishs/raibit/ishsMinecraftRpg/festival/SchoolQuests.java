package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;

import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.inventory.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.*;

/** School NPCs open these repeatable delivery quests from their BetonQuest conversations. */
public final class SchoolQuests implements CommandExecutor, Listener {
    private record Offer(
            String station, String team, String result, String story, Map<String, Integer> cost) {}

    private record Menu(String station, List<Offer> offers) {}

    private final FestivalGame game;
    private final Map<UUID, Menu> open = new HashMap<>();
    private List<Offer> offers = List.of();

    SchoolQuests(FestivalGame game) {
        this.game = game;
    }

    public void load(FileConfiguration config, Set<String> itemIds, Set<String> stationIds) {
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
            next.add(new Offer(station, team, result, s.getString("story", ""), cost));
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
        offers = List.copyOf(next);
        for (UUID id : List.copyOf(open.keySet())) {
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.closeInventory();
        }
        open.clear();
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

    private static String display(String id) {
        if (Material.getMaterial(id) != null) return id;
        ItemStack item = CustomItems.create(id);
        return item == null ? id : item.getItemMeta().getDisplayName();
    }

    private void show(Player p, String station) {
        if (!p.isOnline() || !nearby(p, station)) {
            p.sendMessage("경기에 참가한 뒤 학교 NPC 옆에서 의뢰를 이용하세요.");
            return;
        }
        String team = game.match.team(p.getUniqueId());
        List<Offer> choices =
                offers.stream()
                        .filter(
                                o ->
                                        o.station.equals(station)
                                                && (o.team.isEmpty() || o.team.equals(team)))
                        .toList();
        Inventory inv =
                PluginGui.create(
                        PluginGui.Type.FESTIVAL_QUEST,
                        Math.max(9, ((choices.size() + 8) / 9) * 9),
                        "학교 의뢰 · 재료를 건네기");
        for (int i = 0; i < choices.size(); i++) {
            Offer o = choices.get(i);
            ItemStack icon = CustomItems.create(o.result);
            ItemMeta meta = icon.getItemMeta();
            List<String> lore = new ArrayList<>(List.of(o.story, "필요한 재료"));
            o.cost.forEach((id, n) -> lore.add(display(id) + " × " + n));
            lore.add("눌러서 제출하고 보상 받기");
            meta.setLore(lore);
            icon.setItemMeta(meta);
            inv.setItem(i, icon);
        }
        p.openInventory(inv);
        open.put(p.getUniqueId(), new Menu(station, choices));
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
        ItemStack[] items = p.getInventory().getStorageContents();
        for (int i = 0; i < items.length; i++) if (items[i] != null) items[i] = items[i].clone();
        for (var cost : offer.cost.entrySet()) {
            int remaining = cost.getValue();
            for (int i = 0; i < items.length && remaining > 0; i++) {
                ItemStack item = items[i];
                if (item == null) continue;
                String custom = CustomItems.getId(item);
                if (!cost.getKey().equals(custom == null ? item.getType().name() : custom))
                    continue;
                if (custom == null && item.hasItemMeta()) continue;
                int take = Math.min(remaining, item.getAmount());
                remaining -= take;
                if (take == item.getAmount()) items[i] = null;
                else item.setAmount(item.getAmount() - take);
            }
            if (remaining > 0) {
                p.sendMessage(display(cost.getKey()) + " 재료가 부족합니다.");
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
            p.sendMessage("의뢰 완료 · " + display(offer.result));
            return;
        }
        p.sendMessage("보상을 받을 인벤토리 한 칸을 비워 주세요.");
    }
}
