package kr.ishs.raibit.display;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

public final class Display implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        PayloadTypeRegistry.clientboundPlay().register(Scene.TYPE, Scene.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(Scene.TYPE, (scene, context) -> Broadcast.receive(scene));
    }
}
