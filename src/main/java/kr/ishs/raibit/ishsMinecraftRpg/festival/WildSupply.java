package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.Block;
import org.bukkit.block.data.type.Leaves;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.Ageable;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockBreakEvent;
import org.bukkit.event.block.LeavesDecayEvent;
import org.bukkit.event.entity.CreatureSpawnEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Keeps quest materials within reach in the wild: apples from the leaves of any tree, and pigs and
 * chickens where cows alone had filled the animal limit. The numbers are {@code wild} in gameplay.yml.
 */
public final class WildSupply implements Listener {
    private final FestivalGame game;

    public WildSupply(FestivalGame game) {
        this.game = game;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBreak(BlockBreakEvent e) {
        if (!e.isDropItems() || e.getPlayer().getGameMode() == GameMode.CREATIVE) return;
        Block b = e.getBlock();
        if (GameplayConfig.leafAppleChance <= 0 || !game.isWild(b.getWorld()) || !Tag.LEAVES.isTagged(b.getType())) return;
        // These tools take the leaves themselves.
        ItemStack tool = e.getPlayer().getInventory().getItemInMainHand();
        if (tool.getType() == Material.SHEARS || tool.containsEnchantment(Enchantment.SILK_TOUCH)) return;
        dropApple(b);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDecay(LeavesDecayEvent e) {
        dropApple(e.getBlock());
    }

    private void dropApple(Block b) {
        if (GameplayConfig.leafAppleChance <= 0 || !game.isWild(b.getWorld()) || !Tag.LEAVES.isTagged(b.getType())) return;
        // Leaves placed by a player are persistent.
        if (!(b.getBlockData() instanceof Leaves leaves) || leaves.isPersistent()) return;
        if (ThreadLocalRandom.current().nextDouble() < GameplayConfig.leafAppleChance)
            b.getWorld().dropItemNaturally(b.getLocation(), new ItemStack(Material.APPLE));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSpawn(CreatureSpawnEvent e) {
        if (e.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL || !swaps(e.getEntity())) return;
        e.setCancelled(true);
        LivingEntity cow = e.getEntity();
        Location at = e.getLocation();
        EntityType kind = pick(cow.getUniqueId(), GameplayConfig.WILD_COW_MIX);
        boolean baby = baby(cow);
        Bukkit.getScheduler().runTask(game.plugin, () -> spawn(at, kind, baby));
    }

    /** Cows from before this rule change over as somebody comes near them. */
    @EventHandler
    public void onLoad(EntitiesLoadEvent e) {
        if (!game.isWild(e.getWorld())) return;
        List<Entity> cows = null;
        for (Entity entity : e.getEntities()) {
            if (!swaps(entity)) continue;
            if (cows == null) cows = new ArrayList<>();
            cows.add(entity);
        }
        if (cows == null) return;
        List<Entity> toSwap = cows;
        Bukkit.getScheduler().runTask(game.plugin, () -> {
            for (Entity cow : toSwap) {
                if (!cow.isValid() || !swaps(cow)) continue;
                spawn(cow.getLocation(), pick(cow.getUniqueId(), GameplayConfig.WILD_COW_MIX), baby(cow));
                cow.remove();
            }
        });
    }

    /** Whether this is a wild cow whose place another animal takes. Bred, named and leashed cows stay. */
    private boolean swaps(Entity e) {
        return e.getType() == EntityType.COW
                && e.getEntitySpawnReason() == CreatureSpawnEvent.SpawnReason.NATURAL
                && game.isWild(e.getWorld())
                && e.customName() == null
                && !((LivingEntity) e).isLeashed()
                && pick(e.getUniqueId(), GameplayConfig.WILD_COW_MIX) != EntityType.COW;
    }

    private static boolean baby(Entity e) {
        return e instanceof Ageable a && !a.isAdult();
    }

    private static void spawn(Location at, EntityType kind, boolean baby) {
        Entity made = at.getWorld().spawnEntity(at, kind, CreatureSpawnEvent.SpawnReason.NATURAL);
        if (baby && made instanceof Ageable a) a.setBaby();
    }

    /** The same cow always gets the same answer, so one that stays a cow is not asked again and again. */
    static EntityType pick(UUID id, Map<EntityType, Integer> mix) {
        int total = 0;
        for (int weight : mix.values()) total += weight;
        if (total <= 0) return EntityType.COW;
        int at = Math.floorMod(id.hashCode(), total);
        for (var entry : mix.entrySet()) if ((at -= entry.getValue()) < 0) return entry.getKey();
        return EntityType.COW;
    }
}
