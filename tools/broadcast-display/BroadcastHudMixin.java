package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.feed.SplitScreen;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class BroadcastHudMixin {
    @Shadow private Component overlayMessageString;
    @Shadow private int overlayMessageTime;

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void prepare(GuiGraphicsExtractor gui, DeltaTracker delta, CallbackInfo ci) {
        SplitScreen.prepare(gui, overlayMessageTime > 0 ? overlayMessageString : null);
    }

    @Inject(method = "onDisconnected", at = @At("HEAD"))
    private void release(CallbackInfo ci) {
        SplitScreen.release();
    }

    @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true)
    private void hideLocatorBar(CallbackInfo ci) {
        if (SplitScreen.drawing()) ci.cancel();
    }

    @Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void labels(GuiGraphicsExtractor gui, DeltaTracker delta, CallbackInfo ci) {
        if (SplitScreen.labels(gui, overlayMessageString)) ci.cancel();
    }
}
