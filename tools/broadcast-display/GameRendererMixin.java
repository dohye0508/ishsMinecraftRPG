package kr.ishs.raibit.broadcast;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.ishs.raibit.display.Broadcast;
import net.caffeinemc.mods.sodium.client.util.FogParameters;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Unique
    private GameRenderer self() {
        return (GameRenderer) (Object) this;
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void tickCameras(CallbackInfo ci) {
        if (Broadcast.screen(self())) Broadcast.tick();
    }

    @Inject(method = "update", at = @At("HEAD"))
    private void changeScene(DeltaTracker delta, CallbackInfo ci) {
        if (Broadcast.screen(self())) Broadcast.frame(delta);
    }

    @WrapWithCondition(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/extract/LevelExtractor;extract(Lnet/minecraft/client/DeltaTracker;Lnet/minecraft/client/Camera;F)V"))
    private boolean extractWorld(LevelExtractor extractor, DeltaTracker delta, Camera camera, float partial) {
        return !Broadcast.split(self());
    }

    @WrapWithCondition(method = "extract", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;extractRenderState(Lnet/minecraft/client/DeltaTracker;ZZ)V"))
    private boolean extractGui(Gui gui, DeltaTracker delta, boolean world, boolean loaded) {
        return !Broadcast.inPane();
    }

    @Inject(method = "render", at = @At("HEAD"))
    private void renderPanes(DeltaTracker delta, boolean advance, CallbackInfo ci) {
        if (Broadcast.screen(self())) Broadcast.panes(delta);
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;renderLevel(Lnet/minecraft/client/DeltaTracker;)V"))
    private void renderWorld(GameRenderer renderer, DeltaTracker delta, Operation<Void> original) {
        if (Broadcast.split(renderer)) Broadcast.compose();
        else Broadcast.draw(renderer, () -> original.call(renderer, delta));
    }

    @WrapWithCondition(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/LevelRenderer;doEntityOutline()V"))
    private boolean renderOutline(LevelRenderer world) {
        return !Broadcast.split(self());
    }

    @WrapWithCondition(method = "render", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"),
            @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/render/GuiRenderer;endFrame()V")})
    private boolean renderGui(GuiRenderer gui) {
        return !Broadcast.inPane();
    }
}
