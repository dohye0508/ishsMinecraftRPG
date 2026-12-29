package kr.ishs.raibit.ishsMinecraftRpg.listener;

import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.gui.PluginGui;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import kr.ishs.raibit.ishsMinecraftRpg.stat.StatGUI;
import kr.ishs.raibit.ishsMinecraftRpg.stat.StatManager;
import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;

public class StatListener implements Listener {

    private final PlayerManager playerManager;
    private final StatManager statManager;

    public StatListener(PlayerManager playerManager, StatManager statManager) {
        this.playerManager = playerManager;
        this.statManager = statManager;
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        // 플레이어 데이터가 로드된 후 스탯 적용
        statManager.applyStats(player);
        statManager.updateActionBar(player);
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        statManager.onQuit(event.getPlayer().getUniqueId());
    }

    /**
     * 리스폰하면 HP 를 가득 채운다. (커스텀 HP 는 죽어도 0 으로 남아 있어서, 채워 주지 않으면
     * 리스폰 직후 아주 작은 피해에도 계속 죽는다)
     */
    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        statManager.applyStats(player); // 최대 HP 다시 계산
        data.setCurrentHp(data.getMaxHp());

        // 바닐라가 리스폰 때 체력을 채운 다음에 체력바와 액션바를 맞춘다
        Bukkit.getScheduler().runTaskLater(IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class), () -> {
            if (player.isOnline()) {
                statManager.updateHealthBar(player);
                statManager.updateActionBar(player);
            }
        }, 1L);
    }

    /**
     * 피해 6 이 HP 6 이 되도록 하트 비율로 줄여서 마인크래프트에 맡긴다. 피해를 취소하지 않으므로 밀려남, 붉은 번쩍임,
     * 맞은 뒤 잠깐의 무적, 추가 하트, 불사의 토템이 그대로 동작한다. 다른 리스너가 취소한 피해(예: 인증 전 무적 처리)는
     * 건드리지 않는다. 세상 밖으로 떨어지거나 /kill 로 죽는 피해는 줄이지 않는다.
     */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    @SuppressWarnings("removal")
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;
        if (event.getCause() == EntityDamageEvent.DamageCause.VOID
                || event.getCause() == EntityDamageEvent.DamageCause.KILL) return;

        // 최대 HP 가 아직 계산되지 않았으면(저장 파일의 0 그대로) 먼저 계산한다.
        if (data.getMaxHp() <= 0) statManager.applyStats(player);

        // 무적 시간에는 직전보다 센 피해의 차이만 들어온다. 서버는 직전 피해를 줄인 값(하트)으로 기억하므로 HP 로 되돌려 비교한다.
        EntityDamageEvent.DamageModifier recent = EntityDamageEvent.DamageModifier.INVULNERABILITY_REDUCTION;
        if (event.isApplicable(recent) && event.getDamage(recent) < 0) {
            double last = StatManager.toHp(-event.getDamage(recent), data.getMaxHp());
            if (event.getDamage() <= last + 0.01) {
                event.setCancelled(true);
                return;
            }
            event.setDamage(recent, -last);
        }

        double hearts = 0;
        for (EntityDamageEvent.DamageModifier part : EntityDamageEvent.DamageModifier.values()) {
            if (part == EntityDamageEvent.DamageModifier.ABSORPTION || !event.isApplicable(part)) continue;
            double scaled = StatManager.toHearts(event.getDamage(part), data.getMaxHp());
            event.setDamage(part, scaled);
            hearts += scaled;
        }
        if (event.isApplicable(EntityDamageEvent.DamageModifier.ABSORPTION))
            event.setDamage(EntityDamageEvent.DamageModifier.ABSORPTION,
                    -Math.min(player.getAbsorptionAmount(), Math.max(0, hearts)));
    }

    /** /stat GUI 클릭: 클릭한 칸의 스탯을 올린다. (스탯 위치와 올라가는 양은 gameplay.yml) */
    @EventHandler
    public void onInventoryClick(InventoryClickEvent event) {
        if (!PluginGui.is(event, PluginGui.Type.STATS)) return;
        event.setCancelled(true);

        // GUI 위쪽 칸을 클릭한 경우만 처리 (내 인벤토리 클릭은 무시)
        if (event.getClickedInventory() != event.getView().getTopInventory()) return;

        Player player = (Player) event.getWhoClicked();
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        GameplayConfig.StatDef stat = GameplayConfig.statBySlot(event.getRawSlot());
        if (stat == null) return;

        int amount = event.isShiftClick() ? GameplayConfig.shiftClickAmount : GameplayConfig.clickAmount;
        if (data.getStatPoints() < amount) {
            Messages.send(player, "stat.not-enough-points");
            return;
        }

        data.addStat(stat.id, amount);
        data.setStatPoints(data.getStatPoints() - amount);
        statManager.applyStats(player); // 스탯 재적용
        StatGUI.open(player); // GUI 갱신
    }

    @EventHandler
    public void onInventoryDrag(org.bukkit.event.inventory.InventoryDragEvent event) {
        if (PluginGui.is(event, PluginGui.Type.STATS)) {
            event.setCancelled(true);
        }
    }
}
