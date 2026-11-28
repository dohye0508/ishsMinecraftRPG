package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectTypeCategory;

import java.util.Objects;

public final class FestivalRules implements Listener {
    private final FestivalGame game;
    private final NamespacedKey schoolShot;

    public FestivalRules(FestivalGame game) {
        this.game = game;
        schoolShot = new NamespacedKey(game.plugin, "school_shot");
    }

    private boolean builder(Player p) {
        return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("ishsrpg.festival.admin");
    }

    private boolean field(World w) {
        return FestivalGame.isMain(w) || game.isWild(w);
    }

    private static Player owner(Entity e) {
        if (e instanceof Player p) return p;
        if (e instanceof Projectile shot && shot.getShooter() instanceof Player p) return p;
        if (e instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) return p;
        if (e instanceof Tameable pet && pet.getOwner() instanceof Player p) return p;
        return null;
    }

    private boolean blocked(Entity source, Player a, Player b) {
        return source.getPersistentDataContainer().has(schoolShot, PersistentDataType.BYTE)
                || !game.canHarm(a, b);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void launch(ProjectileLaunchEvent e) {
        if (e.getEntity().getShooter() instanceof Player p && game.atSchool(p.getLocation()))
            e.getEntity()
                    .getPersistentDataContainer()
                    .set(schoolShot, PersistentDataType.BYTE, (byte) 1);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void projectileHit(ProjectileHitEvent e) {
        if (!(e.getHitEntity() instanceof Player p) || !field(p.getWorld())) return;
        Player a = owner(e.getEntity());
        if (a != null && a != p && blocked(e.getEntity(), a, p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void pvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !field(victim.getWorld())) return;
        Player attacker = owner(e.getDamager());
        if (attacker == null) attacker = owner(e.getDamageSource().getCausingEntity());
        if (attacker == null || attacker == victim) return;
        if (blocked(e.getDamager(), attacker, victim)) e.setCancelled(true);
        else if (e.getFinalDamage() > 0) game.combat(attacker, victim);
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void knockback(EntityKnockbackByEntityEvent e) {
        if (e.getEntity() instanceof Player p && field(p.getWorld())) {
            Player a = owner(e.getSourceEntity());
            if (a != null && blocked(e.getSourceEntity(), a, p)) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void fire(EntityCombustByEntityEvent e) {
        if (e.getEntity() instanceof Player p && field(p.getWorld())) {
            Player a = owner(e.getCombuster());
            if (a != null && blocked(e.getCombuster(), a, p)) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void splash(PotionSplashEvent e) {
        Player a = owner(e.getPotion());
        if (a == null
                || !field(a.getWorld())
                || e.getPotion().getEffects().stream()
                        .noneMatch(
                                effect ->
                                        effect.getType().getCategory()
                                                == PotionEffectTypeCategory.HARMFUL)) return;
        for (LivingEntity target : e.getAffectedEntities())
            if (target instanceof Player p && p != a) {
                if (blocked(e.getPotion(), a, p)) e.setIntensity(p, 0);
                else game.combat(a, p);
            }
    }

    @EventHandler(ignoreCancelled = true)
    public void lingering(LingeringPotionSplashEvent e) {
        if (e.getEntity().getPersistentDataContainer().has(schoolShot, PersistentDataType.BYTE))
            e.getAreaEffectCloud()
                    .getPersistentDataContainer()
                    .set(schoolShot, PersistentDataType.BYTE, (byte) 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void cloud(AreaEffectCloudApplyEvent e) {
        var cloud = e.getEntity();
        if (!(cloud.getSource() instanceof Player a) || !field(cloud.getWorld())) return;
        var effects = new java.util.ArrayList<>(cloud.getCustomEffects());
        if (cloud.getBasePotionType() != null)
            effects.addAll(cloud.getBasePotionType().getPotionEffects());
        if (effects.stream()
                .noneMatch(
                        effect ->
                                effect.getType().getCategory() == PotionEffectTypeCategory.HARMFUL))
            return;
        e.getAffectedEntities()
                .removeIf(
                        target -> {
                            if (!(target instanceof Player p) || p == a) return false;
                            if (blocked(cloud, a, p)) return true;
                            game.combat(a, p);
                            return false;
                        });
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void damage(EntityDamageEvent e) {
        if (e.getEntity() instanceof Player p && e.getFinalDamage() > 0) game.cancelRecall(p);
    }

    @EventHandler(ignoreCancelled = true)
    public void move(PlayerMoveEvent e) {
        if (!e.hasChangedPosition()) return;
        Player p = e.getPlayer();
        game.cancelRecall(p);
        if (e.getTo() == null || !FestivalGame.isMain(e.getTo().getWorld()) || !game.playing(p))
            return;
        var portal = game.settings().portal;
        Block below = e.getTo().getBlock().getRelative(0, -1, 0);
        if (portal.at(below)
                && below.getType() == Material.LODESTONE
                && !portal.at(e.getFrom().getBlock().getRelative(0, -1, 0)))
            Bukkit.getScheduler()
                    .runTask(
                            game.plugin,
                            () -> {
                                if (p.isOnline()
                                        && FestivalGame.isMain(p.getWorld())
                                        && portal.at(
                                                p.getLocation().getBlock().getRelative(0, -1, 0)))
                                    game.portal(p);
                            });
    }

    @EventHandler(ignoreCancelled = true)
    public void teleport(PlayerTeleportEvent e) {
        Player player = e.getPlayer();
        var cause = e.getCause();
        if (FestivalGame.isMain(e.getFrom().getWorld())
                && game.playing(player)
                && (cause == PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                        || cause == PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT
                        || cause == PlayerTeleportEvent.TeleportCause.CHORUS_FRUIT)) {
            e.setCancelled(true);
            return;
        }
        game.cancelRecall(player);
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        game.cancelRecall(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void interact(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick()) return;
        Player p = e.getPlayer();
        if (FestivalGame.isMain(p.getWorld())
                && game.playing(p)
                && (e.getMaterial() == Material.ENDER_PEARL
                        || e.getMaterial() == Material.CHORUS_FRUIT)) {
            e.setUseItemInHand(Event.Result.DENY);
        }
        String itemId = CustomItems.getId(e.getItem());
        if (itemId != null
                && (game.settings().weapons.containsKey(itemId)
                        || game.settings().legendary.contains(itemId)))
            e.setUseItemInHand(Event.Result.DENY);
        if (e.getHand() != EquipmentSlot.HAND
                || e.getAction() != Action.RIGHT_CLICK_BLOCK
                || e.getClickedBlock() == null) return;
        Block b = e.getClickedBlock();
        if (!FestivalGame.isMain(b.getWorld()) || builder(p)) return;
        if (game.settings().portal.at(b) && b.getType() == Material.LODESTONE) {
            e.setCancelled(true);
            game.portal(p);
            return;
        }
        String team = game.settings().coreAt(b);
        if (team != null && b.getType() == Material.BEACON) {
            e.setCancelled(true);
            game.attack(p, team, p.getInventory().getItemInMainHand());
        }
    }

    private NamespacedKey bridgeKey(Block b) {
        return new NamespacedKey(
                game.plugin, "bridge_" + (b.getX() & 15) + "_" + b.getY() + "_" + (b.getZ() & 15));
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void place(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        Player p = e.getPlayer();
        if (!FestivalGame.isMain(b.getWorld()) || builder(p)) return;
        var s = game.settings();
        if (!game.playing(p)
                || game.atSchool(b.getLocation())
                || !s.arena.contains(b.getLocation())
                || !s.bridges.contains(b.getType())
                || s.bases.values().stream()
                        .anyMatch(
                                base ->
                                        base.home().at(b)
                                                || base.home().at(b.getRelative(0, -1, 0))))
            e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void markPlaced(BlockPlaceEvent e) {
        Block b = e.getBlockPlaced();
        if (FestivalGame.isMain(b.getWorld()) && !builder(e.getPlayer()))
            b.getChunk()
                    .getPersistentDataContainer()
                    .set(bridgeKey(b), PersistentDataType.STRING, b.getType().name());
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void breakBlock(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (!FestivalGame.isMain(b.getWorld()) || builder(e.getPlayer())) return;
        String placed =
                b.getChunk()
                        .getPersistentDataContainer()
                        .get(bridgeKey(b), PersistentDataType.STRING);
        if (!game.playing(e.getPlayer())
                || game.atSchool(b.getLocation())
                || !Objects.equals(placed, b.getType().name())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void unmark(BlockBreakEvent e) {
        Block b = e.getBlock();
        if (FestivalGame.isMain(b.getWorld()))
            b.getChunk().getPersistentDataContainer().remove(bridgeKey(b));
    }

    @EventHandler(ignoreCancelled = true)
    public void explode(EntityExplodeEvent e) {
        if (FestivalGame.isMain(e.getLocation().getWorld())) e.blockList().clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void explode(BlockExplodeEvent e) {
        if (FestivalGame.isMain(e.getBlock().getWorld())) e.blockList().clear();
    }

    @EventHandler(ignoreCancelled = true)
    public void piston(BlockPistonExtendEvent e) {
        if (FestivalGame.isMain(e.getBlock().getWorld()) && !e.getBlocks().isEmpty())
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void piston(BlockPistonRetractEvent e) {
        if (FestivalGame.isMain(e.getBlock().getWorld()) && !e.getBlocks().isEmpty())
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void change(EntityChangeBlockEvent e) {
        if (FestivalGame.isMain(e.getBlock().getWorld()) && !(e.getEntity() instanceof Player))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void protectMap(PlayerInteractEvent e) {
        Block b = e.getClickedBlock();
        if (b == null || !FestivalGame.isMain(b.getWorld()) || builder(e.getPlayer())) return;
        if (e.getAction() == Action.PHYSICAL && b.getType() == Material.FARMLAND) {
            e.setCancelled(true);
            return;
        }
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK) return;
        String type = e.getMaterial().name();
        if (type.endsWith("_AXE")
                || type.endsWith("_HOE")
                || type.endsWith("_SHOVEL")
                || type.endsWith("_BUCKET")
                || type.endsWith("_SPAWN_EGG")
                || type.endsWith("_DYE")
                || type.equals("BONE_MEAL")
                || type.equals("FLINT_AND_STEEL")
                || type.equals("FIRE_CHARGE")) e.setUseItemInHand(Event.Result.DENY);
        if (b.getType().name().startsWith("POTTED_") || b.getType() == Material.FLOWER_POT)
            e.setUseInteractedBlock(Event.Result.DENY);
    }

    @EventHandler(ignoreCancelled = true)
    public void bucket(PlayerBucketEmptyEvent e) {
        if (FestivalGame.isMain(e.getPlayer().getWorld()) && !builder(e.getPlayer()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void fill(PlayerBucketFillEvent e) {
        if (FestivalGame.isMain(e.getPlayer().getWorld()) && !builder(e.getPlayer()))
            e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void ignite(BlockIgniteEvent e) {
        if (FestivalGame.isMain(e.getBlock().getWorld())
                && (e.getPlayer() == null || !builder(e.getPlayer()))) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void portal(PlayerPortalEvent e) {
        if (field(e.getFrom().getWorld()) && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void takeBook(PlayerTakeLecternBookEvent e) {
        if (FestivalGame.isMain(e.getPlayer().getWorld())
                && game.settings().library.at(e.getLectern().getBlock())
                && !builder(e.getPlayer())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void died(PlayerDeathEvent e) {
        Player p = e.getEntity();
        game.cancelRecall(p);
        if (!game.match.playing(p.getUniqueId())) return;
        boolean eliminated = game.match.death(p.getUniqueId());
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.setDroppedExp(0);
        e.getDrops().clear();
        for (int slot = 0; slot < p.getInventory().getSize(); slot++) {
            ItemStack item = p.getInventory().getItem(slot);
            if (item == null
                    || !game.settings().drops.contains(item.getType())
                    || item.hasItemMeta()) continue;
            e.getDrops().add(item.clone());
            p.getInventory().setItem(slot, null);
        }
        if (eliminated) {
            p.sendMessage("마지막 목숨을 잃었습니다. 관전으로 전환합니다.");
            game.announceWinner();
        }
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void respawn(PlayerRespawnEvent e) {
        Player p = e.getPlayer();
        String team = game.match.team(p.getUniqueId());
        if (team == null || !game.auth(p)) return;
        boolean spectator = game.match.eliminated(p.getUniqueId());
        if (!spectator && !game.match.running()) return;
        e.setRespawnLocation(
                spectator
                        ? kr.ishs.raibit.ishsMinecraftRpg.MapConfig.firstSpawnLocation(
                                FestivalGame.mainWorld())
                        : game.settings().bases.get(team).home().center(FestivalGame.mainWorld()));
        if (spectator)
            Bukkit.getScheduler()
                    .runTask(
                            game.plugin,
                            () -> {
                                if (p.isOnline()) p.setGameMode(GameMode.SPECTATOR);
                            });
    }
}
