package kr.ishs.raibit.ishsMinecraftRpg.festival;

import io.papermc.paper.event.entity.EntityPushedByEntityAttackEvent;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.Container;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.hanging.HangingBreakEvent;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BlockStateMeta;
import org.bukkit.inventory.meta.BundleMeta;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffectTypeCategory;

import java.util.*;

public final class FestivalRules implements Listener {
    /** Player data key of the items kept through a death until there is room for them. */
    static final String KEPT_ITEMS = "festival_kept_items";
    /** Chunk data keys marking bridge blocks players placed: {@code bridge_<x>_<y>_<z>}, x and z within the chunk. */
    static final String BRIDGE = "bridge_";
    private final FestivalGame game;
    private final NamespacedKey schoolShot;
    private final NamespacedKey shotOwner;
    private final NamespacedKey keptItems;

    public FestivalRules(FestivalGame game) {
        this.game = game;
        schoolShot = new NamespacedKey(game.plugin, "school_shot");
        shotOwner = new NamespacedKey(game.plugin, "festival_shooter");
        keptItems = new NamespacedKey(game.plugin, KEPT_ITEMS);
    }

    static boolean builder(Player p) {
        return p.getGameMode() == GameMode.CREATIVE && p.hasPermission("ishsrpg.festival.admin");
    }

    private boolean field(World w) {
        return FestivalGame.isMain(w) || game.isWild(w);
    }

    private record PlayerAttack(UUID id, boolean firedAtSchool) {
        boolean against(Player target) {
            return !target.getUniqueId().equals(id);
        }
    }

    private PlayerAttack attackSource(Entity entity) {
        if (entity == null) return null;
        var tags = entity.getPersistentDataContainer();
        boolean fromSchool = tags.has(schoolShot, PersistentDataType.BYTE);
        UUID id = null;
        if (entity instanceof Player p) id = p.getUniqueId();
        else if (entity instanceof Projectile shot && shot.getShooter() instanceof Player p)
            id = p.getUniqueId();
        else if (entity instanceof AreaEffectCloud cloud && cloud.getSource() instanceof Player p)
            id = p.getUniqueId();
        else if (entity instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p)
            id = p.getUniqueId();
        else if (entity instanceof Tameable pet && pet.getOwner() != null)
            id = pet.getOwner().getUniqueId();
        if (id == null) {
            String saved = tags.get(shotOwner, PersistentDataType.STRING);
            if (saved != null) id = UUID.fromString(saved);
        }
        if (id == null && !fromSchool) return null;
        return new PlayerAttack(id, fromSchool);
    }

    private boolean blocked(PlayerAttack source, Player target) {
        if (source.firedAtSchool || source.id == null) return true;
        Player shooter = Bukkit.getPlayer(source.id);
        return shooter == null
                ? !game.canHitFromField(source.id, target)
                : !game.canHarm(shooter, target);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void launch(ProjectileLaunchEvent e) {
        if (!(e.getEntity().getShooter() instanceof Player p) || !field(p.getWorld())) return;
        var tags = e.getEntity().getPersistentDataContainer();
        tags.set(shotOwner, PersistentDataType.STRING, p.getUniqueId().toString());
        if (game.atSchool(p.getLocation())) tags.set(schoolShot, PersistentDataType.BYTE, (byte) 1);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void projectileHit(ProjectileHitEvent e) {
        if (!(e.getHitEntity() instanceof Player p) || !field(p.getWorld())) return;
        PlayerAttack source = attackSource(e.getEntity());
        if (source != null && source.against(p) && blocked(source, p)) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void pvp(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim) || !field(victim.getWorld())) return;
        PlayerAttack source = attackSource(e);
        if (source == null || !source.against(victim)) return;
        if (blocked(source, victim)) e.setCancelled(true);
        else if (e.getFinalDamage() > 0) game.combat(source.id, victim);
    }

    private PlayerAttack attackSource(EntityDamageByEntityEvent hit) {
        PlayerAttack source = attackSource(hit.getDamager());
        return source != null ? source : attackSource(hit.getDamageSource().getCausingEntity());
    }

    // 일반 PvP 제한을 통과한 뒤, 같은 HIGH 순서의 StatListener가 피해를 자체 HP로 처리하며 취소하기 전에 본다.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void broadcastPvp(EntityDamageByEntityEvent e) {
        if (!game.broadcast.running() || !(e.getEntity() instanceof Player victim)
                || !field(victim.getWorld()) || e.getFinalDamage() <= 0) return;
        PlayerAttack source = attackSource(e);
        if (source != null && source.against(victim) && !blocked(source, victim))
            game.broadcast.fight(source.id, victim.getUniqueId());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void knockback(EntityPushedByEntityAttackEvent e) {
        if (e.getEntity() instanceof Player p && field(p.getWorld())) {
            PlayerAttack source = attackSource(e.getPushedBy());
            if (source != null && source.against(p) && blocked(source, p)) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void fire(EntityCombustByEntityEvent e) {
        if (e.getEntity() instanceof Player p && field(p.getWorld())) {
            PlayerAttack source = attackSource(e.getCombuster());
            if (source != null && source.against(p) && blocked(source, p)) e.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void splash(PotionSplashEvent e) {
        if (!field(e.getPotion().getWorld())) return;
        PlayerAttack source = attackSource(e.getPotion());
        if (source == null
                || e.getPotion().getEffects().stream()
                        .noneMatch(
                                effect ->
                                        effect.getType().getCategory()
                                                == PotionEffectTypeCategory.HARMFUL)) return;
        for (LivingEntity target : e.getAffectedEntities())
            if (target instanceof Player p && source.against(p)) {
                if (blocked(source, p)) e.setIntensity(p, 0);
                else game.combat(source.id, p);
            }
    }

    @EventHandler(ignoreCancelled = true)
    public void lingering(LingeringPotionSplashEvent e) {
        PlayerAttack source = attackSource(e.getEntity());
        if (source == null) return;
        var tags = e.getAreaEffectCloud().getPersistentDataContainer();
        if (source.id != null) tags.set(shotOwner, PersistentDataType.STRING, source.id.toString());
        if (source.firedAtSchool) tags.set(schoolShot, PersistentDataType.BYTE, (byte) 1);
    }

    @EventHandler(ignoreCancelled = true)
    public void cloud(AreaEffectCloudApplyEvent e) {
        var cloud = e.getEntity();
        if (!field(cloud.getWorld())) return;
        PlayerAttack source = attackSource(cloud);
        if (source == null) return;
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
                            if (!(target instanceof Player p) || !source.against(p)) return false;
                            if (blocked(source, p)) return true;
                            game.combat(source.id, p);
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
        if (game.hasActiveRecall(p)) game.cancelRecall(p);
        if (!e.hasChangedBlock()) return;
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

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broadcastTeleport(PlayerTeleportEvent e) {
        if (game.broadcast.running()) game.broadcast.teleporting(e.getPlayer(), e.getFrom(), e.getTo());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void broadcastTrack(PlayerTrackEntityEvent e) {
        if (game.broadcast.active(e.getPlayer()) && e.getEntity() instanceof Player target)
            game.broadcast.tracked(target);
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        game.broadcast.unavailable(e.getPlayer());
        game.cancelRecall(e.getPlayer());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void interact(PlayerInteractEvent e) {
        if (!e.getAction().isRightClick()) return;
        Player p = e.getPlayer();
        boolean main = FestivalGame.isMain(p.getWorld());
        if (main
                && game.playing(p)
                && (e.getMaterial() == Material.ENDER_PEARL
                        || e.getMaterial() == Material.CHORUS_FRUIT)) {
            e.setUseItemInHand(Event.Result.DENY);
        }
        String itemId = CustomItems.getId(e.getItem());
        boolean siegeItem =
                itemId != null
                        && (game.settings().weapons.containsKey(itemId)
                                || game.settings().legendary.contains(itemId));
        boolean opensBlock = false;
        if (siegeItem) {
            e.setUseItemInHand(Event.Result.DENY);
            Block clicked = e.getAction() == Action.RIGHT_CLICK_BLOCK ? e.getClickedBlock() : null;
            if (clicked != null && takesHeldItem(clicked.getType()))
                e.setUseInteractedBlock(Event.Result.DENY);
            else opensBlock = clicked != null && clicked.getType().isInteractable();
        }
        boolean isBuilder = builder(p);
        Block used = e.getAction() == Action.RIGHT_CLICK_BLOCK ? e.getClickedBlock() : null;
        if (used != null && !isBuilder && FestivalGame.isMain(used.getWorld()) && game.quests.isSceneBlock(used)) {
            // Both hands, so the off hand cannot open or fill the block either.
            e.setCancelled(true);
            if (e.getHand() == EquipmentSlot.HAND) game.quests.useScene(p, used);
            return;
        }
        if (e.getHand() != EquipmentSlot.HAND) return;
        if (e.getAction() == Action.RIGHT_CLICK_BLOCK && e.getClickedBlock() != null) {
            Block b = e.getClickedBlock();
            if (!FestivalGame.isMain(b.getWorld()) || isBuilder) return;
            if (game.settings().portal.at(b) && b.getType() == Material.LODESTONE) {
                e.setCancelled(true);
                game.portal(p);
                return;
            }
            String team = game.settings().coreAt(b);
            if (team != null && b.getType() == Material.BEACON) {
                e.setCancelled(true);
                game.attack(p, team, p.getInventory().getItemInMainHand());
                return;
            }
            if (game.settings().library.at(b)
                    && b.getType() == Material.LECTERN
                    && game.quests.readSecret(p)) {
                e.setCancelled(true);
                return;
            }
        }
        if (main
                && !isBuilder
                && !opensBlock
                && itemId != null
                && game.settings().weapons.containsKey(itemId)) {
            if (game.siege.useAimed(p, e.getItem())) e.setCancelled(true);
        }
    }

    private static final Set<String> TAKES_HELD_EXACT =
            Set.of(
                    "COMPOSTER",
                    "DECORATED_POT",
                    "CHISELED_BOOKSHELF",
                    "FLOWER_POT",
                    "JUKEBOX",
                    "LECTERN",
                    "BEEHIVE",
                    "BEE_NEST",
                    "RESPAWN_ANCHOR",
                    "END_PORTAL_FRAME",
                    "VAULT",
                    "TRIAL_SPAWNER",
                    "SPAWNER");

    /** Blocks whose right-click would swallow or convert a held club item. */
    static boolean takesHeldItem(Material type) {
        String name = type.name();
        return name.contains("CAULDRON")
                || name.endsWith("SHELF")
                || name.startsWith("POTTED_")
                || name.endsWith("CAMPFIRE")
                || TAKES_HELD_EXACT.contains(name);
    }

    private NamespacedKey bridgeKey(Block b) {
        return new NamespacedKey(
                game.plugin, BRIDGE + (b.getX() & 15) + "_" + b.getY() + "_" + (b.getZ() & 15));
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

    private Player resolvePlayer(Entity entity) {
        if (entity instanceof Player p) return p;
        if (entity instanceof Projectile shot && shot.getShooter() instanceof Player p) return p;
        if (entity instanceof TNTPrimed tnt && tnt.getSource() instanceof Player p) return p;
        return null;
    }

    private boolean isDecorativeEntity(Entity entity) {
        return entity instanceof Hanging
                || (entity instanceof ArmorStand
                        && !game.siege.isDevice(entity)
                        && !entity.hasMetadata("NPC"));
    }

    @EventHandler(ignoreCancelled = true)
    public void breakHangingByEntity(HangingBreakByEntityEvent e) {
        if (!FestivalGame.isMain(e.getEntity().getWorld())) return;
        Player p = resolvePlayer(e.getRemover());
        if (p == null || !builder(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void breakHanging(HangingBreakEvent e) {
        if (FestivalGame.isMain(e.getEntity().getWorld())
                && e.getCause() == HangingBreakEvent.RemoveCause.EXPLOSION) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void manipulateArmorStand(PlayerArmorStandManipulateEvent e) {
        if (FestivalGame.isMain(e.getRightClicked().getWorld())
                && !e.getRightClicked().hasMetadata("NPC")
                && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void interactFrame(PlayerInteractEntityEvent e) {
        if (e.getRightClicked() instanceof ItemFrame
                && FestivalGame.isMain(e.getRightClicked().getWorld())
                && !builder(e.getPlayer())) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void interactDecorativeAt(PlayerInteractAtEntityEvent e) {
        Entity target = e.getRightClicked();
        if (!FestivalGame.isMain(target.getWorld()) || builder(e.getPlayer())) return;
        if (target instanceof ItemFrame
                || (target instanceof ArmorStand
                        && !game.siege.isDevice(target)
                        && !target.hasMetadata("NPC"))) {
            e.setCancelled(true);
        }
    }

    @EventHandler(ignoreCancelled = true)
    public void damageDecorativeByEntity(EntityDamageByEntityEvent e) {
        if (!FestivalGame.isMain(e.getEntity().getWorld()) || !isDecorativeEntity(e.getEntity())) return;
        Player p = resolvePlayer(e.getDamager());
        if (p == null || !builder(p)) e.setCancelled(true);
    }

    @EventHandler(ignoreCancelled = true)
    public void damageDecorative(EntityDamageEvent e) {
        if (!FestivalGame.isMain(e.getEntity().getWorld()) || !isDecorativeEntity(e.getEntity())) return;
        switch (e.getCause()) {
            case BLOCK_EXPLOSION,
                    ENTITY_EXPLOSION,
                    FIRE,
                    FIRE_TICK,
                    LAVA,
                    LIGHTNING,
                    PROJECTILE -> e.setCancelled(true);
            default -> {}
        }
    }

    static boolean isProtectedItem(ItemStack item) {
        return item != null
                && (CustomItems.getId(item) != null
                        || TravelStar.is(item)
                        || TravelStar.isOldSkill(item));
    }

    static boolean isDroppableResource(Material type, boolean protectedItem, Set<Material> drops) {
        return type != null && !protectedItem && drops.contains(type);
    }

    private boolean dropsOnDeath(ItemStack item) {
        return item != null
                && !item.isEmpty()
                && isDroppableResource(item.getType(), isProtectedItem(item), game.settings().drops);
    }

    private boolean collectDeathDrops(ItemStack item, List<ItemStack> outDrops, int depth) {
        if (item == null || item.isEmpty() || depth > 8) return false;
        if (dropsOnDeath(item)) {
            outDrops.add(item.clone());
            return true;
        }
        if (isProtectedItem(item) || !item.hasItemMeta()) return false;
        ItemMeta meta = item.getItemMeta();
        if (meta instanceof BundleMeta bundle) {
            List<ItemStack> kept = new ArrayList<>();
            boolean changed = false;
            for (ItemStack child : bundle.getItems()) {
                if (child == null || child.isEmpty()) continue;
                ItemStack copy = child.clone();
                if (collectDeathDrops(copy, outDrops, depth + 1)) {
                    changed = true;
                } else {
                    if (!copy.equals(child)) changed = true;
                    kept.add(copy);
                }
            }
            if (changed) {
                bundle.setItems(kept);
                item.setItemMeta(bundle);
            }
            return false;
        }
        if (meta instanceof BlockStateMeta bsm
                && bsm.hasBlockState()
                && bsm.getBlockState() instanceof Container container) {
            var inv = container.getInventory();
            boolean changed = false;
            for (int i = 0; i < inv.getSize(); i++) {
                ItemStack child = inv.getItem(i);
                if (child == null || child.isEmpty()) continue;
                ItemStack copy = child.clone();
                if (collectDeathDrops(copy, outDrops, depth + 1)) {
                    inv.setItem(i, null);
                    changed = true;
                } else if (!copy.equals(child)) {
                    inv.setItem(i, copy);
                    changed = true;
                }
            }
            if (changed) {
                bsm.setBlockState(container);
                item.setItemMeta(bsm);
            }
        }
        return false;
    }

    // The game closes personal workstations after PlayerDeathEvent and drops their contents.
    // Only collect the player's inputs. Shared storage and unclaimed recipe outputs stay in place.
    private List<ItemStack> takePersonalInputs(Player player) {
        List<ItemStack> items = new ArrayList<>();
        ItemStack cursor = player.getItemOnCursor();
        if (!cursor.isEmpty()) {
            items.add(cursor.clone());
            player.setItemOnCursor(null);
        }
        var view = player.getOpenInventory();
        switch (view.getType()) {
            case CRAFTING,
                    WORKBENCH,
                    ANVIL,
                    ENCHANTING,
                    SMITHING,
                    GRINDSTONE,
                    STONECUTTER,
                    CARTOGRAPHY,
                    LOOM,
                    MERCHANT,
                    BEACON -> {
                var top = view.getTopInventory();
                for (int slot = 0; slot < top.getSize(); slot++) {
                    if (view.getSlotType(slot) == InventoryType.SlotType.RESULT) continue;
                    ItemStack item = top.getItem(slot);
                    if (item != null && !item.isEmpty()) {
                        items.add(item.clone());
                        top.clear(slot);
                    }
                }
            }
            default -> {}
        }
        return items;
    }

    private void keepPersonalInputs(PlayerDeathEvent event) {
        Player player = event.getEntity();
        List<ItemStack> overflow = new ArrayList<>();
        for (ItemStack item : takePersonalInputs(player)) {
            if (collectDeathDrops(item, event.getDrops(), 0)) continue;
            overflow.addAll(player.getInventory().addItem(item).values());
        }
        if (overflow.isEmpty()) return;
        var data = player.getPersistentDataContainer();
        byte[] saved = data.get(keptItems, PersistentDataType.BYTE_ARRAY);
        if (saved != null)
            overflow.addAll(Arrays.asList(ItemStack.deserializeItemsFromBytes(saved)));
        data.set(
                keptItems,
                PersistentDataType.BYTE_ARRAY,
                ItemStack.serializeItemsAsBytes(overflow));
        player.sendMessage("보존한 아이템은 인벤토리에 빈칸이 생기면 돌려드립니다.");
    }

    public void returnKeptItems(Player player) {
        var data = player.getPersistentDataContainer();
        if (!data.has(keptItems) || player.isDead() || player.getInventory().firstEmpty() < 0)
            return;
        var stored =
                ItemStack.deserializeItemsFromBytes(
                        data.get(keptItems, PersistentDataType.BYTE_ARRAY));
        var remaining = player.getInventory().addItem(stored).values();
        if (remaining.isEmpty()) data.remove(keptItems);
        else
            data.set(
                    keptItems,
                    PersistentDataType.BYTE_ARRAY,
                    ItemStack.serializeItemsAsBytes(remaining));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void died(PlayerDeathEvent e) {
        Player p = e.getEntity();
        game.cancelRecall(p);
        if (!game.match.playing(p.getUniqueId())) return;
        game.broadcast.unavailable(p);
        String team = game.match.team(p.getUniqueId());
        boolean eliminated = game.match.death(p.getUniqueId());
        e.setKeepInventory(true);
        e.setKeepLevel(true);
        e.setDroppedExp(0);
        e.getDrops().clear();
        for (int slot = 0; slot < p.getInventory().getSize(); slot++) {
            ItemStack item = p.getInventory().getItem(slot);
            if (item == null || item.isEmpty()) continue;
            ItemStack copy = item.clone();
            if (collectDeathDrops(copy, e.getDrops(), 0)) {
                p.getInventory().setItem(slot, null);
            } else if (!copy.equals(item)) {
                p.getInventory().setItem(slot, copy);
            }
        }
        keepPersonalInputs(e);
        if (eliminated) {
            p.sendMessage("마지막 목숨을 잃었습니다. 관전으로 전환합니다.");
            Bukkit.broadcastMessage(p.getName() + " (" + team + ")님이 마지막 목숨을 잃었습니다.");
            if (!game.match.alive(team)) Bukkit.broadcastMessage(team + " 동아리가 탈락했습니다.");
            game.announceWinner();
            game.siege.refresh();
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
