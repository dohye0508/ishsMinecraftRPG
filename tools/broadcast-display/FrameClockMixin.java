package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Broadcast;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 한 프레임에 양쪽을 그려도 셰이더의 시간은 한 번만 흐른다. */
@Mixin(value = {SystemTimeUniforms.FrameCounter.class, SystemTimeUniforms.Timer.class}, remap = false)
abstract class FrameClockMixin {
    @Inject(method = "beginFrame", at = @At("HEAD"), cancellable = true)
    private void oncePerFrame(CallbackInfo ci) {
        if (Broadcast.inPane()) ci.cancel();
    }
}
