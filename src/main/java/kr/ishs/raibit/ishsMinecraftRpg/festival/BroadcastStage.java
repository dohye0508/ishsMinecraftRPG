package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.*;

/**
 * 화면 모드를 설치한 중계 계정. 경기장 가운데에서 모든 거점의 청크를 받아 두고, 클라이언트에는 카메라 번호와 자막만 보낸다.
 * 계정이 움직이지 않으므로 장면을 바꾸거나 두 곳을 함께 비출 때 지형을 새로 받지 않는다.
 */
final class BroadcastStage extends BroadcastView {
    static final String CHANNEL = "ishsrpg:display";
    /** 클라이언트가 다음 장면을 준비하는 동안 이전 카메라도 계속 움직인다. */
    private static final long LINGER = 1_500;
    private static final int MARGIN = 4;
    private final Location hub;
    private final int reach;
    private final BroadcastEcho echo;
    private final Map<BroadcastTake, Long> retired = new LinkedHashMap<>();
    private List<BroadcastTake> takes = List.of();
    private BroadcastTake approaching;
    private long movedAt;
    private long onAirSince;
    private boolean home;
    private World world;
    private byte[] sent;

    BroadcastStage(FestivalGame game, Player screen, GameMode previous) {
        super(game, screen, previous);
        hub = hub(game.settings());
        reach = reach(game.settings());
        echo = new BroadcastEcho(game.plugin, screen);
        enter(hub);
    }

    private static Location hub(FestivalSettings settings) {
        var x = settings.bases.values().stream().mapToInt(base -> base.core().x()).summaryStatistics();
        var z = settings.bases.values().stream().mapToInt(base -> base.core().z()).summaryStatistics();
        return new Location(FestivalGame.mainWorld(), (x.getMin() + x.getMax()) / 2.0, 120, (z.getMin() + z.getMax()) / 2.0);
    }

    /** 가장 먼 거점과 그 둘레까지 담는 청크 거리. */
    private static int reach(FestivalSettings settings) {
        Location hub = hub(settings);
        double far = settings.bases.values().stream()
                .mapToDouble(base -> Math.hypot(base.core().x() - hub.getX(), base.core().z() - hub.getZ())).max().orElse(0);
        return Math.min(32, (int) Math.ceil(far / 16) + MARGIN);
    }

    /** 이 거리보다 짧으면 서버가 먼 선수와 카메라를 중계 계정에 보내지 않는다. */
    static boolean tracksFarEnough(FestivalSettings settings) {
        var config = Bukkit.spigot().getSpigotConfig();
        return List.of("players", "display").stream().allMatch(type -> {
            String path = "entity-tracking-range." + type;
            int fallback = config.getInt("world-settings.default." + path, 128);
            return config.getInt("world-settings." + FestivalGame.mainWorld().getName() + "." + path, fallback)
                    >= reach(settings) * 16;
        });
    }

    private boolean covers(Location at) {
        double range = (reach - 2) * 16;
        return at.getWorld() == hub.getWorld() && Math.hypot(at.getX() - hub.getX(), at.getZ() - hub.getZ()) <= range;
    }

    private boolean covers(BroadcastDirector.Shot shot) {
        if (shot.base() != null) return true;
        Player player = Bukkit.getPlayer(shot.player());
        return player != null && covers(player.getLocation());
    }

    @Override
    boolean together(BroadcastDirector.Shot a, BroadcastDirector.Shot b) {
        return covers(a) && covers(b);
    }

    // 야생에 다녀오면 학교 지형을 다시 받아야 하므로 그곳에서 싸울 때만 찾아간다.
    @Override
    List<Player> cast(List<Player> live, BroadcastDirector director) {
        home = live.stream().anyMatch(p -> covers(p.getLocation()));
        if (!home) return live;
        return live.stream().filter(p -> covers(p.getLocation()) || director.busy(p.getUniqueId())).toList();
    }

    @Override
    void show(BroadcastDirector director, BroadcastDirector.Shot first, BroadcastDirector.Shot second,
              boolean firstPerson, long now) {
        List<BroadcastTake> next = new ArrayList<>();
        next.add(take(first));
        if (second != null) next.add(take(second));
        for (BroadcastTake take : takes) if (!next.contains(take)) retired.put(take, now);
        retired.keySet().removeAll(next);
        takes = next;
        takes.getFirst().firstPerson(second == null && firstPerson);
        publish(director);
    }

    private BroadcastTake take(BroadcastDirector.Shot shot) {
        for (BroadcastTake take : takes) if (Objects.equals(take.shot, shot)) return take;
        for (BroadcastTake take : retired.keySet()) if (Objects.equals(take.shot, shot)) return take;
        return new BroadcastTake(game, screen, shot);
    }

    @Override
    void frame(BroadcastDirector director, long now) {
        transition.frame();
        retired.entrySet().removeIf(entry -> {
            if (now - entry.getValue() <= LINGER) return false;
            entry.getKey().close();
            return true;
        });
        for (BroadcastTake take : retired.keySet()) take.film(now, false);
        for (BroadcastTake take : takes) take.film(now, takes.size() == 2);

        if (screen.getWorld() != world) {
            // 월드를 옮기면 클라이언트가 카메라를 모두 잊는다.
            world = screen.getWorld();
            sent = null;
        }
        if (publish(director)) {
            approaching = null;
            if (onAirSince == 0) onAirSince = now;
            settle(now);
        } else {
            onAirSince = 0;
            approach(director, now);
        }
        echo.follow(takes.stream().map(BroadcastTake::eye).filter(Objects::nonNull).toList());
    }

    /** 클라이언트가 볼 수 있는 장면만 보낸다. 하나도 없으면 이전 화면을 그대로 둔다. */
    private boolean publish(BroadcastDirector director) {
        List<BroadcastTake> ready = takes.stream().filter(this::visible).toList();
        if (ready.isEmpty()) return false;
        boolean packed = game.plugin.itemPacks().loaded(screen);
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeByte(ready.size());
            for (BroadcastTake take : ready) {
                out.writeInt(take.eye().getEntityId());
                out.writeUTF(BroadcastCaption.label(take.caption(director.fixed(), packed), packed));
            }
            // 클라이언트가 거점마다 지형을 미리 그려 두게 한다.
            if (sent == null && screen.getWorld() == hub.getWorld()) {
                var bases = game.settings().bases.values();
                out.writeByte(bases.size());
                for (var base : bases) {
                    out.writeInt(base.core().x());
                    out.writeInt(base.core().y() + 8);
                    out.writeInt(base.core().z());
                }
            }
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
        send(bytes.toByteArray());
        return true;
    }

    private void send(byte[] scene) {
        if (Arrays.equals(scene, sent)) return;
        sent = scene;
        screen.sendPluginMessage(game.plugin, CHANNEL, scene);
    }

    private boolean visible(BroadcastTake take) {
        Entity eye = take.eye();
        return eye != null && eye.isValid() && eye.isTrackedBy(screen) && sent(screen, eye.getLocation());
    }

    /** 야생이나 아직 받지 못한 곳은 화면을 가리고 직접 찾아간다. */
    private void approach(BroadcastDirector director, long now) {
        BroadcastTake take = takes.getFirst();
        if (leftHome(take, director)) return;
        boolean waiting = take == approaching && now - movedAt < PATIENCE;
        if (take.eye() != null && waiting) return;
        if (take.eye() == null || take == approaching) {
            approaching = null;
            if (take.shot != null && take.shot.player() != null) director.unavailable(take.shot.player(), now);
            return;
        }
        approaching = take;
        movedAt = now;
        Location seat = take.seat();
        transition.begin(seat, take.title());
        enter(seat);
    }

    /** 싸우지 않고 야생으로 떠난 선수는 따라가지 않고 다음 장면을 고를 때까지 기다린다. */
    private boolean leftHome(BroadcastTake take, BroadcastDirector director) {
        if (!home || take.shot == null || take.shot.player() == null || director.busy(take.shot.player())) return false;
        Player player = Bukkit.getPlayer(take.shot.player());
        return player != null && !covers(player.getLocation());
    }

    /** 장면이 올라간 뒤에는 계정이 움직여도 화면에 보이지 않는다. */
    private void settle(long now) {
        if (transition.covering() || now - onAirSince < 1_000) return;
        Location eye = takes.getFirst().eye().getLocation();
        if (takes.stream().allMatch(take -> take.eye() != null && covers(take.eye().getLocation()))) {
            if (screen.getWorld() != hub.getWorld() || screen.getLocation().distanceSquared(hub) > 4) enter(hub);
        } else if (screen.getLocation().distanceSquared(eye) > 64 * 64) enter(eye);
    }

    private void enter(Location seat) {
        boolean main = seat.getWorld() == hub.getWorld();
        // 야생에서는 다른 참가자와 같은 거리만 불러온다.
        screen.setSendViewDistance(main ? reach : -1);
        screen.setViewDistance(main ? reach : -1);
        screen.setSimulationDistance(main ? 2 : -1);
        screen.teleport(seat);
    }

    @Override
    void close() {
        super.close();
        takes.forEach(BroadcastTake::close);
        retired.keySet().forEach(BroadcastTake::close);
        echo.close();
        if (!screen.isOnline()) return;
        send(new byte[] {0});
        screen.setSendViewDistance(-1);
        screen.setViewDistance(-1);
        screen.setSimulationDistance(-1);
    }
}
