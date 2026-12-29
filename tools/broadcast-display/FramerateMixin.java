package kr.ishs.raibit.broadcast;

import com.mojang.blaze3d.platform.FramerateLimitTracker;
import kr.ishs.raibit.display.Broadcast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** 1분 넘게 입력이 없으면 30프레임, 10분이면 10프레임으로 낮추는 기본 동작을 중계 중에만 끈다. */
@Mixin(FramerateLimitTracker.class)
abstract class FramerateMixin {
    @Inject(method = "getThrottleReason", at = @At("HEAD"), cancellable = true)
    private void neverIdle(CallbackInfoReturnable<FramerateLimitTracker.FramerateThrottleReason> reason) {
        if (Broadcast.active()) reason.setReturnValue(FramerateLimitTracker.FramerateThrottleReason.NONE);
    }
}
