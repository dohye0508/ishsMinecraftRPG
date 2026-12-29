package kr.ishs.raibit.broadcast;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightmapRenderStateExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(GameRenderer.class)
public interface GameRendererAccess {
    @Mutable @Accessor("mainCamera") void mainCamera(Camera camera);

    @Accessor("lightmapRenderStateExtractor") LightmapRenderStateExtractor lightmapRenderStateExtractor();
}
