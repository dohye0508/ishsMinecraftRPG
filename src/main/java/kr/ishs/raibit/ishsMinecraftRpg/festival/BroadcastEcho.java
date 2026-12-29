package kr.ishs.raibit.ishsMinecraftRpg.festival;

import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Constructor;
import java.lang.reflect.RecordComponent;
import java.util.*;

/**
 * 카메라 옆에 있는 선수가 받는 소리와 입자를 중계 계정에도 보낸다. 서버는 이런 패킷을 가까운 사람에게만 보내는데,
 * Bukkit에는 먼 곳의 소리를 듣는 방법이 없어 서버 내부 클래스를 쓴다.
 * 서버 버전이 바뀌어 내부 클래스가 달라지면 한 번만 경고하고 소리 없이 중계한다.
 */
final class BroadcastEcho {
    private static final String NAME = "ishsrpg-broadcast";
    private static final double EARSHOT = 24;
    /** 한 카메라에 붙이는 선수 수. 자기가 낸 소리는 자기에게 오지 않으므로 둘 이상이 필요하다. */
    private static final int WITNESSES = 3;
    private static final int REMEMBERED = 256;

    private final Player screen;
    private final Set<Class<?>> kinds = new HashSet<>();
    private final Map<Player, Channel> witnesses = new HashMap<>();
    private Channel output;

    BroadcastEcho(Plugin plugin, Player screen) {
        this.screen = screen;
        try {
            for (String kind : List.of("Sound", "SoundEntity", "LevelParticles", "LevelEvent", "Explode", "BlockDestruction"))
                kinds.add(Class.forName("net.minecraft.network.protocol.game.Clientbound" + kind + "Packet"));
            Channel channel = channel(screen);
            channel.pipeline().addBefore("packet_handler", NAME, new Mixer());
            output = channel;
        } catch (ReflectiveOperationException | RuntimeException error) {
            plugin.getLogger().warning("중계 화면에 먼 곳의 소리와 입자를 보낼 수 없습니다: " + error);
        }
    }

    private static Channel channel(Player player) throws ReflectiveOperationException {
        Object handle = player.getClass().getMethod("getHandle").invoke(player);
        Object listener = handle.getClass().getField("connection").get(handle);
        Object connection = listener.getClass().getField("connection").get(listener);
        return (Channel) connection.getClass().getField("channel").get(connection);
    }

    void follow(List<Entity> cameras) {
        if (output == null) return;
        Set<Player> near = new HashSet<>();
        for (Entity camera : cameras) {
            camera.getWorld().getNearbyPlayers(camera.getLocation(), EARSHOT, p -> p != screen).stream()
                    .sorted(Comparator.comparingDouble(p -> p.getLocation().distanceSquared(camera.getLocation())))
                    .limit(WITNESSES).forEach(near::add);
        }
        witnesses.entrySet().removeIf(entry -> {
            if (near.remove(entry.getKey())) return false;
            detach(entry.getValue());
            return true;
        });
        for (Player player : near) {
            try {
                Channel channel = channel(player);
                channel.pipeline().addBefore("packet_handler", NAME, new Witness());
                witnesses.put(player, channel);
            } catch (ReflectiveOperationException | RuntimeException left) {
                // 막 접속을 끊은 선수는 다음 틱에 목록에서 빠진다.
            }
        }
    }

    private static void detach(Channel channel) {
        channel.eventLoop().execute(() -> {
            if (channel.pipeline().get(NAME) != null) channel.pipeline().remove(NAME);
        });
    }

    void close() {
        witnesses.values().forEach(BroadcastEcho::detach);
        witnesses.clear();
        if (output != null) detach(output);
        output = null;
    }

    private final class Witness extends ChannelOutboundHandlerAdapter {
        private final Channel to = output;

        @Override
        public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) {
            if (kinds.contains(packet.getClass())) to.writeAndFlush(packet);
            context.write(packet, promise);
        }
    }

    /** 서버는 한 사건을 여러 사람에게 같은 객체로 보내므로 이미 받은 객체는 버린다. */
    private final class Mixer extends ChannelOutboundHandlerAdapter {
        private final Set<Object> heard = Collections.newSetFromMap(new IdentityHashMap<>());
        private final Deque<Object> order = new ArrayDeque<>();

        @Override
        public void write(ChannelHandlerContext context, Object packet, ChannelPromise promise) throws Exception {
            if (kinds.contains(packet.getClass())) {
                if (!heard.add(packet)) {
                    promise.setSuccess();
                    return;
                }
                order.add(packet);
                if (order.size() > REMEMBERED) heard.remove(order.remove());
                packet = still(packet);
            }
            context.write(packet, promise);
        }

        // 폭발 패킷에는 선수를 밀어내는 힘이 들어 있다. 중계 계정은 제자리에 둔다.
        private Object still(Object packet) throws ReflectiveOperationException {
            if (!packet.getClass().getSimpleName().equals("ClientboundExplodePacket")) return packet;
            RecordComponent[] parts = packet.getClass().getRecordComponents();
            Class<?>[] types = new Class<?>[parts.length];
            Object[] values = new Object[parts.length];
            for (int i = 0; i < parts.length; i++) {
                types[i] = parts[i].getType();
                values[i] = types[i] == Optional.class ? Optional.empty() : parts[i].getAccessor().invoke(packet);
            }
            Constructor<?> copy = packet.getClass().getConstructor(types);
            return copy.newInstance(values);
        }
    }
}
