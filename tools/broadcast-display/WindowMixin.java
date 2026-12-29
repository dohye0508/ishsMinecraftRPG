package kr.ishs.raibit.broadcast;

import com.mojang.blaze3d.platform.Window;
import kr.ishs.raibit.display.Broadcast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Window.class)
abstract class WindowMixin {
    @Inject(method = "getWidth", at = @At("HEAD"), cancellable = true)
    private void halfWidth(CallbackInfoReturnable<Integer> width) {
        if (Broadcast.inPane()) width.setReturnValue(Broadcast.width);
    }
}
