package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Broadcast;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Hud.class)
abstract class HudMixin {
    @Inject(method = "extractHotbarAndDecorations", at = @At("HEAD"), cancellable = true)
    private void hideLocatorBar(GuiGraphicsExtractor gui, DeltaTracker delta, CallbackInfo ci) {
        if (!Broadcast.onAir()) return;
        // 점수판보다 먼저 그려서 가운데 글자를 가리지 않는다.
        Broadcast.divider(gui);
        ci.cancel();
    }

    @Inject(method = "extractOverlayMessage", at = @At("HEAD"), cancellable = true)
    private void captions(GuiGraphicsExtractor gui, DeltaTracker delta, CallbackInfo ci) {
        if (!Broadcast.onAir()) return;
        Broadcast.captions(gui);
        ci.cancel();
    }
}
