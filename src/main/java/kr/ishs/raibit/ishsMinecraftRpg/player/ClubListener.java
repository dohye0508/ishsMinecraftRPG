package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalMatch;
import kr.ishs.raibit.ishsMinecraftRpg.gui.MenuPick;
import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * 동아리 고르기와 옮기기. 경기 중에도 이동의 별이나 /동아리 로 언제든 옮길 수 있다.
 * 동아리가 없는 사람은 고를 때까지 움직이거나 상호작용할 수 없다. (config.yml 의 club-free-players 는 예외)
 */
public class ClubListener implements Listener, TabExecutor {
    /** 베드락은 앞 창이 닫히는 동안 연 창을 버리므로 조금 기다렸다가 다시 연다. */
    private static final long REOPEN_TICKS = 10L;

    private final IshsMinecraftRpg plugin;
    /** 서버에서는 창이 열려 있는데 걸으려 한 사람. 화면에는 창이 뜨지 않은 것이라 다시 연다. */
    private final Set<UUID> walking = new HashSet<>();

    public ClubListener(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player p)) return true;
        if (!plugin.getAuthManager().isAuthenticated(p)) {
            Messages.send(p, "club.must-auth");
            return true;
        }
        PlayerData data = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (data == null) return true;

        if (args.length == 0) {
            Messages.send(p, "club.current", "club", data.hasClub() ? data.getClub() : Messages.get("club.current-none"));
            Messages.send(p, "club.usage", "clubs", String.join(", ", joinable()));
            ClubGUI.openClubGUI(p);
        } else if (args[0].equals(Messages.get("club.keyword-leave"))) {
            leave(p, data);
        } else {
            join(p, args[args.length - 1].toUpperCase(Locale.ROOT)); // "/동아리 WIN", "/동아리 가입 WIN"
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String label, String[] args) {
        if (args.length != 1) return List.of();
        return joinable().stream().filter(id -> id.startsWith(args[0].toUpperCase(Locale.ROOT))).toList();
    }

    private List<String> joinable() {
        return ClubConfig.all().stream().map(club -> club.id).filter(plugin.festival().match::joinable).toList();
    }

    private void leave(Player p, PlayerData data) {
        if (!data.hasClub()) {
            Messages.send(p, "club.leave-none");
            return;
        }
        if (!MapConfig.clubFree(p.getName())) {
            Messages.send(p, "club.must-choose");
            ClubGUI.openClubGUI(p);
            return;
        }
        plugin.festival().assign(p.getUniqueId(), "");
        Messages.send(p, "club.left", "club", data.getClub());
        change(p, data, null);
    }

    private void change(Player p, PlayerData data, String club) {
        plugin.festival().cancelRecall(p); // 옮기기 전 거점으로 가던 중이면 멈춘다
        data.setClub(club);
        // 보너스 스탯은 영구 가산하지 않고 소속 동아리에 따라 동적으로 적용한다.
        plugin.getStatManager().applyStats(p);
        PlayerManager.getInstance().savePlayerData(p.getUniqueId(), data);
    }

    private void join(Player p, String choice) {
        PlayerData data = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (data == null) return;
        FestivalMatch match = plugin.festival().match;
        ClubConfig.Club club = ClubConfig.all().stream().filter(c -> c.id.equals(choice)).findFirst().orElse(null);
        if (club != null && club.id.equals(data.getClub())) {
            p.closeInventory();
            Messages.send(p, "club.current", "club", club.id);
            return;
        }
        if (club == null || !match.joinable(club.id)) {
            Messages.send(p, "club.unavailable", "club", choice);
            return;
        }
        if (!plugin.festival().select(p, club.id)) return;
        change(p, data, club.id);
        Messages.send(p, "club.joined", "club", club.id);
        p.closeInventory();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryClick(InventoryClickEvent event) {
        if (!PluginGui.is(event, PluginGui.Type.CLUB)) return;

        // 아이콘을 내 보관함으로 옮겼을 때만 고른 것으로 봅니다.
        String choice = MenuPick.handle(event);
        if (choice == null) return;
        Player p = (Player) event.getWhoClicked();
        Bukkit.getScheduler().runTask(plugin, () -> {
            if (PluginGui.hasOpen(p, PluginGui.Type.CLUB)) join(p, choice);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (PluginGui.is(event, PluginGui.Type.CLUB)) event.setCancelled(true);
    }

    @EventHandler
    public void onInventoryClose(InventoryCloseEvent event) {
        if (!PluginGui.is(event, PluginGui.Type.CLUB)) return;
        Player p = (Player) event.getPlayer();
        if (!needsClub(p)) return;
        Messages.send(p, "club.must-choose");
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            if (p.isOnline() && needsClub(p)) ClubGUI.openClubGUI(p);
        }, REOPEN_TICKS);
    }

    /** 동아리를 골라야만 하는 사람인지 */
    private boolean needsClub(Player p) {
        PlayerData data = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        return data != null && !data.hasClub()
                && !MapConfig.clubFree(p.getName())
                && plugin.getAuthManager().isAuthenticated(p)
                && !plugin.pictureGuide().showing(p)
                && !plugin.festival().broadcast.active(p)
                && FestivalMatch.TEAMS.stream().anyMatch(plugin.festival().match::joinable);
    }

    /** 2초마다. 아직 고르지 않은 사람에게 창이 없으면 다시 띄운다. */
    public void askEveryone() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            boolean stuck = walking.remove(p.getUniqueId());
            if (p.isDead() || !needsClub(p)) continue;
            boolean open = PluginGui.hasOpen(p, PluginGui.Type.CLUB);
            if (open && !stuck) continue;
            p.sendTitle("", Messages.get("club.must-choose-title"), 0, 60, 10);
            if (open) p.closeInventory(); // onInventoryClose 가 다시 연다
            else ClubGUI.openClubGUI(p);
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        walking.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) return;
        Player p = event.getPlayer();
        if (!needsClub(p)) return;
        if (PluginGui.hasOpen(p, PluginGui.Type.CLUB)) walking.add(p.getUniqueId());
        Location stay = from.clone();
        stay.setY(to.getY()); // 떨어지던 중이면 땅에는 내려선다
        stay.setYaw(to.getYaw());
        stay.setPitch(to.getPitch());
        event.setTo(stay);
    }

    private void hold(Player p, Cancellable event) {
        if (needsClub(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        hold(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        hold(event.getPlayer(), event);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent event) {
        hold(event.getPlayer(), event);
    }

    /** 움직일 수 없는 동안에는 때리지도 맞지도 않는다. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player victim) hold(victim, event);
        if (event instanceof EntityDamageByEntityEvent hit && hit.getDamager() instanceof Player attacker) hold(attacker, event);
    }
}
