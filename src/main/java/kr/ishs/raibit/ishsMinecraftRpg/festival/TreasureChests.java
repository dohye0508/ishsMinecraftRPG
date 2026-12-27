package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.block.Block;
import org.bukkit.block.Chest;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.persistence.PersistentDataType;

import java.util.concurrent.ThreadLocalRandom;

/**
 * The treasure chests of the school map. The map file marks each of them; a marked chest gets new
 * loot the first time someone opens it in a round, so nothing has to be scanned or refilled at once.
 */
public final class TreasureChests implements Listener {
    private final FestivalGame game;
    /** Set on the chests in the map file. */
    private final NamespacedKey marker;
    /** Start time of the round a chest was last filled for. */
    private final NamespacedKey filledFor;

    public TreasureChests(FestivalGame game) {
        this.game = game;
        marker = new NamespacedKey(game.plugin, "treasure_chest");
        filledFor = new NamespacedKey(game.plugin, "treasure_round");
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void open(PlayerInteractEvent e) {
        if (e.getAction() != Action.RIGHT_CLICK_BLOCK || e.useInteractedBlock() == Event.Result.DENY) return;
        Block block = e.getClickedBlock();
        if (block.getType() != Material.CHEST
                || !FestivalGame.isMain(block.getWorld())
                || !(block.getState() instanceof Chest chest)
                || !chest.getPersistentDataContainer().has(marker)) return;
        Player p = e.getPlayer();
        if (FestivalRules.builder(p)) return;
        if (!game.playing(p)) {
            e.setUseInteractedBlock(Event.Result.DENY);
            if (e.getHand() == EquipmentSlot.HAND) p.sendMessage("보물상자는 경기 참가자만 경기 중에 열 수 있습니다.");
            return;
        }
        var data = chest.getPersistentDataContainer();
        long round = game.match.startedAt();
        if (data.getOrDefault(filledFor, PersistentDataType.LONG, 0L) == round) return;
        data.set(filledFor, PersistentDataType.LONG, round);
        chest.getSnapshotInventory()
                .setContents(game.settings().treasureAt(block.getY()).roll(ThreadLocalRandom.current()));
        chest.update();
    }
}
