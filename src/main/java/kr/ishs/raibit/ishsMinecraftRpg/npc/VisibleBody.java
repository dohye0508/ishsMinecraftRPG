package kr.ishs.raibit.ishsMinecraftRpg.npc;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.List;

/**
 * 투명한 엔티티를 한 사람에게만 보이게 하는 패킷. Bukkit 에는 사람마다 투명 여부를 정하는 방법이 없어 서버 내부 클래스를 쓴다.
 * 서버 버전이 바뀌어 내부 클래스가 달라지면 한 번만 경고하고 아무 일도 하지 않는다.
 */
final class VisibleBody {
    /** 엔티티 데이터 0번: 불붙음, 웅크림, 투명(0x20) 같은 상태를 모은 한 바이트. 0 이면 모두 꺼진다 */
    private static final int SHARED_FLAGS = 0;

    private static boolean ready, broken;
    private static Object visible;
    private static Constructor<?> packet;
    private static Method handle, send;

    private VisibleBody() {}

    static void send(Player viewer, Entity entity) {
        if (broken) return;
        try {
            if (!ready) prepare(viewer);
            Object player = handle.invoke(viewer);
            Object connection = player.getClass().getField("connection").get(player);
            send.invoke(connection, packet.newInstance(entity.getEntityId(), List.of(visible)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true;
            Bukkit.getLogger().warning("[npcs.yml] 베드락 플레이어에게 교감선생님의 몸을 보여 줄 수 없습니다: " + e);
        }
    }

    private static void prepare(Player viewer) throws ReflectiveOperationException {
        Object bytes = Class.forName("net.minecraft.network.syncher.EntityDataSerializers").getField("BYTE").get(null);
        Constructor<?> value = Class.forName("net.minecraft.network.syncher.SynchedEntityData$DataValue")
                .getConstructor(int.class, Class.forName("net.minecraft.network.syncher.EntityDataSerializer"), Object.class);
        visible = value.newInstance(SHARED_FLAGS, bytes, (byte) 0);
        packet = Class.forName("net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket").getConstructor(int.class, List.class);
        handle = viewer.getClass().getMethod("getHandle");
        send = Class.forName("net.minecraft.server.network.ServerCommonPacketListenerImpl")
                .getMethod("send", Class.forName("net.minecraft.network.protocol.Packet"));
        ready = true;
    }
}
