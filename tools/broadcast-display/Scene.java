package kr.ishs.raibit.display;

import io.netty.buffer.ByteBufInputStream;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.UncheckedIOException;

/** 서버가 고른 카메라와 자막, 그리고 미리 그려 둘 장소. 카메라가 없으면 중계를 끝낸다. */
record Scene(int[] cameras, String[] captions, Vec3[] places) implements CustomPacketPayload {
    static final Type<Scene> TYPE = new Type<>(Identifier.fromNamespaceAndPath("ishsrpg", "display"));
    static final StreamCodec<FriendlyByteBuf, Scene> CODEC = StreamCodec.of((buf, scene) -> {
        throw new UnsupportedOperationException();
    }, Scene::read);

    private static Scene read(FriendlyByteBuf buf) {
        try (var in = new DataInputStream(new ByteBufInputStream(buf))) {
            int count = in.readUnsignedByte();
            if (count > 2) throw new IOException("화면은 두 칸까지 나눌 수 있습니다: " + count);
            int[] cameras = new int[count];
            String[] captions = new String[count];
            for (int i = 0; i < count; i++) {
                cameras[i] = in.readInt();
                captions[i] = in.readUTF();
            }
            // 월드에 들어온 뒤 첫 장면에만 들어 있다.
            Vec3[] places = new Vec3[in.available() > 0 ? in.readUnsignedByte() : 0];
            for (int i = 0; i < places.length; i++) places[i] = new Vec3(in.readInt(), in.readInt(), in.readInt());
            return new Scene(cameras, captions, places);
        } catch (IOException error) {
            throw new UncheckedIOException(error);
        }
    }

    @Override
    public Type<Scene> type() {
        return TYPE;
    }
}
