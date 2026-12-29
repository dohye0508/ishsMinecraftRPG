package kr.ishs.raibit.ishsMinecraftRpg.auth;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import io.papermc.paper.event.player.AsyncChatEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPickupItemEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.InventoryOpenEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.event.vehicle.VehicleEnterEvent;

/**
 * 인증 관련 이벤트 처리기
 * <ul>
 *   <li>접속 시 인증 시작</li>
 *   <li>채팅 입력 가로채기 및 내용 소거 (아이디/비밀번호 입력, 인증 직후 실수 입력 방지)</li>
 *   <li>미인증 플레이어 명령어·이동·텔레포트·상호작용·전투·인벤토리 제한</li>
 * </ul>
 */
public class AuthListener implements Listener {

    private final IshsMinecraftRpg plugin;
    private final AuthManager authManager;

    public AuthListener(IshsMinecraftRpg plugin, AuthManager authManager) {
        this.plugin = plugin;
        this.authManager = authManager;
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();

        // 기존 입장 메시지 제거 (인증 후 AuthManager가 인증 완료자에게만 알림 전송)
        event.joinMessage(null);

        // 접속 직후 대기실과 보호 상태를 함께 적용한다.
        authManager.startAuth(player);
    }

    /** RpgListener 가 퇴장 처리로 동아리 정보를 내리기 전에 알림을 보낸다. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuitNotice(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        PlayerAuthData data = authManager.getAuthData(player);
        if (data == null) return;
        String text = AuthManager.entryText(false, data, player.getName(), AuthManager.clubOf(player));
        authManager.broadcastAuthenticated(AuthManager.legacy(text), player.getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();

        // 미인증 접속자에게 퇴장 정보가 방송되지 않도록 기본 퇴장 메시지는 항상 끈다.
        event.quitMessage(null);

        authManager.onLeave(player);
    }

    /**
     * 채팅 이벤트 - 인증 중인 플레이어의 입력을 가로채고, 인증 직후 실수 입력을 막습니다.
     * 다른 리스너가 취소된 채팅에서 비밀번호를 읽지 못하도록 대상자와 메시지를 함께 비웁니다.
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();

        if (!authManager.isAuthenticated(player)) {
            String message = PlainTextComponentSerializer.plainText().serialize(event.message());
            event.setCancelled(true);
            event.viewers().clear();
            event.message(Component.empty());

            // onChat은 메인 스레드에서 처리 (AuthManager 스레드 안전성 유지)
            plugin.getServer().getScheduler().runTask(plugin, () -> authManager.onChat(player, message));
            return;
        }

        if (authManager.isInPostAuthChatCooldown(player)) {
            event.setCancelled(true);
            event.viewers().clear();
            event.message(Component.empty());
            plugin.getServer().getScheduler().runTask(plugin, () -> Messages.send(player, "auth.chat-cooldown"));
        }
    }

    /**
     * 미인증 플레이어 명령어 제한: 인자 없는 /인증 만 허용하고 나머지는 취소 및 메시지 치환한다.
     * (비밀번호 앞에 / 를 잘못 붙인 경우 다른 리스너로 원문이 전달되지 않도록 차단)
     */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = false)
    public void onCommandPreprocess(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (authManager.isAuthenticated(player)) return;

        if (AuthCommandLogFilter.isAllowedUnauthenticatedCommand(event.getMessage())) return;

        event.setCancelled(true);
        event.setMessage("/blocked");
        if (authManager.getStep(player) == AuthManager.AuthStep.WAITING_PASSWORD) {
            Messages.send(player, "auth.no-slash-password");
        } else {
            Messages.send(player, "auth.command-blocked");
        }
    }

    /**
     * 미인증 플레이어 이동 제한
     * 스폰 지점 주변 반경 내에만 있을 수 있습니다.
     */
    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player player = event.getPlayer();
        if (authManager.isAuthenticated(player)) return;

        Location from = event.getFrom();
        Location to   = event.getTo();
        if (to == null) return;

        // 블록 위치 변경 없으면 허용 (머리 회전만)
        if (from.getBlockX() == to.getBlockX()
                && from.getBlockY() == to.getBlockY()
                && from.getBlockZ() == to.getBlockZ()) return;

        // config.yml의 인증 대기소 중심, auth.lock-size 범위 안에서만 이동 가능
        if (!FestivalGame.isMain(to.getWorld()) || !MapConfig.isInAuthArea(to.getX(), to.getZ())) {
            boolean fromInside = FestivalGame.isMain(from.getWorld()) && MapConfig.isInAuthArea(from.getX(), from.getZ());
            // 이미 대기소 밖에 있으면(리스폰 등) 제자리에 묶지 않고 대기소로 돌려보낸다
            event.setTo(fromInside ? from : MapConfig.authLocation(FestivalGame.mainWorld()));
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        Player player = event.getPlayer();
        if (authManager.isAuthenticated(player)) return;

        Location to = event.getTo();
        if (to != null && FestivalGame.isMain(to.getWorld()) && MapConfig.isInAuthArea(to.getX(), to.getZ())) {
            return;
        }
        event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onDropItem(PlayerDropItemEvent event) {
        if (!authManager.isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onPickupItem(EntityPickupItemEvent event) {
        if (event.getEntity() instanceof Player p && !authManager.isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryClick(InventoryClickEvent event) {
        if (event.getWhoClicked() instanceof Player p && !authManager.isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryDrag(InventoryDragEvent event) {
        if (event.getWhoClicked() instanceof Player p && !authManager.isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInventoryOpen(InventoryOpenEvent event) {
        if (event.getPlayer() instanceof Player p && !authManager.isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (!authManager.isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteract(PlayerInteractEvent event) {
        if (!authManager.isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        if (!authManager.isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        if (!authManager.isAuthenticated(event.getPlayer())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onVehicleEnter(VehicleEnterEvent event) {
        if (event.getEntered() instanceof Player p && !authManager.isAuthenticated(p)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEntityDamageByEntity(EntityDamageByEntityEvent event) {
        Player attacker = null;
        if (event.getDamager() instanceof Player p) {
            attacker = p;
        } else if (event.getDamager() instanceof Projectile proj && proj.getShooter() instanceof Player p) {
            attacker = p;
        }
        if (attacker != null && !authManager.isAuthenticated(attacker)) {
            event.setCancelled(true);
        }
    }

    /** 인증 전에 리스폰하면 월드 스폰이 아니라 인증 대기소에서 다시 시작한다. (대기소 밖에 갇히는 것 방지) */
    @EventHandler(priority = EventPriority.HIGHEST)
    public void onRespawn(PlayerRespawnEvent event) {
        Player player = event.getPlayer();
        if (!MapConfig.authEnabled || authManager.isAuthenticated(player)) return;
        event.setRespawnLocation(MapConfig.authLocation(FestivalGame.mainWorld()));
    }

    /**
     * 미인증 플레이어는 데미지를 받지 않도록 무적 처리 (월드보더, 익사, 낙하 등 방지)
     */
    @EventHandler
    public void onEntityDamage(EntityDamageEvent event) {
        if (!(event.getEntity() instanceof Player player)) return;
        if (!authManager.isAuthenticated(player)) {
            event.setCancelled(true);
        }
    }
}
