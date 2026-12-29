package kr.ishs.raibit.ishsMinecraftRpg.zone;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * zones.yml 에서 enter: false 인 구역(기숙사, 학교 것이 아닌 건물)에 플레이어가 들어가지 못하게 막는다.
 * 걷거나 날아서 들어가려 하면 그 앞에서 멈추고, 탈것·텔레포트·접속으로 안에 있게 되면 마지막에 있던 바깥 자리로 돌려보낸다.
 * 인증 중인 플레이어는 인증 대기소가 그런 건물 안에 있으므로 제외한다. (AuthListener 가 따로 가둔다)
 */
public final class ZoneListener implements Listener {

    /** 안에 들어와 있는 사람을 찾는 주기 (10틱 = 0.5초) */
    private static final long CHECK_TICKS = 10L;
    private static final long MESSAGE_GAP_MILLIS = 2000L;

    private record LastChecked(World world, int bx, int bz, long zonesVersion) {}

    private final IshsMinecraftRpg plugin;
    /** 마지막으로 확인한, 들어가도 되는 자리 */
    private final Map<UUID, Location> lastAllowed = new HashMap<>();
    private final Map<UUID, LastChecked> lastChecked = new HashMap<>();
    private final Map<UUID, Long> lastMessage = new HashMap<>();

    public ZoneListener(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
    }

    public void start() {
        Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            for (Player p : Bukkit.getOnlinePlayers()) if (limited(p)) check(p);
        }, CHECK_TICKS, CHECK_TICKS);
    }

    private boolean limited(Player p) {
        boolean builder = p.getGameMode() == GameMode.CREATIVE || p.getGameMode() == GameMode.SPECTATOR;
        return !(builder && Zones.buildersCanEnter()) && !p.isDead()
                && FestivalGame.isMain(p.getWorld()) && plugin.getAuthManager().isAuthenticated(p);
    }

    private void check(Player p) {
        UUID uuid = p.getUniqueId();
        Location here = p.getLocation();
        int bx = here.getBlockX(), bz = here.getBlockZ();
        long ver = Zones.version();
        LastChecked prev = lastChecked.get(uuid);
        if (prev != null && prev.world() == here.getWorld() && prev.bx() == bx && prev.bz() == bz && prev.zonesVersion() == ver) {
            return;
        }
        Zones.Zone zone = Zones.at(here);
        if (zone.enter()) {
            lastAllowed.put(uuid, here);
            lastChecked.put(uuid, new LastChecked(here.getWorld(), bx, bz, ver));
            return;
        }
        lastChecked.remove(uuid);
        Location back = lastAllowed.get(uuid);
        // 설정을 다시 읽어 그 자리도 막혔을 수 있다
        if (back == null || !Zones.at(back).enter()) back = MapConfig.firstSpawnLocation(here.getWorld());
        p.leaveVehicle();
        p.setFallDistance(0);
        p.teleport(back);
        tell(p, zone);
    }

    // 맵 경계(MapBorderListener)도 HIGH 이고 먼저 등록되므로, 경계에서 고친 목적지를 이어받아 판정한다
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        if (!event.hasChangedBlock()) return;
        Location from = event.getFrom(), to = event.getTo();
        if (from.getBlockX() == to.getBlockX() && from.getBlockZ() == to.getBlockZ()) return;
        if (!limited(event.getPlayer())) return;
        double[] stop = Zones.stop(from.getX(), from.getZ(), to.getX(), to.getZ());
        if (stop == null) return;

        Location place = to.clone();
        place.setX(stop[0]);
        place.setZ(stop[1]);
        // 내리막 계단으로 들어가려다 멈춘 경우 지금 서 있는 바닥 속에 끼지 않게 한다
        if (((Entity) event.getPlayer()).isOnGround()) place.setY(Math.max(from.getY(), to.getY()));
        event.setTo(place);
        tell(event.getPlayer(), Zones.at(to.getX(), to.getZ()));
    }

    /** 엔더 진주 등으로 뛰어드는 것은 던진 자리에 그대로 두고 막는다. 명령어 텔레포트는 막지 않고 check 가 돌려보낸다. */
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onTeleport(PlayerTeleportEvent event) {
        var cause = event.getCause();
        if (cause != PlayerTeleportEvent.TeleportCause.ENDER_PEARL
                && cause != PlayerTeleportEvent.TeleportCause.CONSUMABLE_EFFECT) return;
        Zones.Zone zone = Zones.at(event.getTo());
        if (zone.enter() || !limited(event.getPlayer())) return;
        event.setCancelled(true);
        tell(event.getPlayer(), zone);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID uuid = event.getPlayer().getUniqueId();
        lastAllowed.remove(uuid);
        lastChecked.remove(uuid);
        lastMessage.remove(uuid);
    }

    private void tell(Player p, Zones.Zone zone) {
        long now = System.currentTimeMillis();
        Long last = lastMessage.get(p.getUniqueId());
        if (last != null && now - last < MESSAGE_GAP_MILLIS) return;
        lastMessage.put(p.getUniqueId(), now);
        plugin.getStatManager().notice(p, zone.message() != null
                ? Messages.color(zone.message())
                : Messages.get("zone.blocked", "zone", zone.name()));
    }
}
