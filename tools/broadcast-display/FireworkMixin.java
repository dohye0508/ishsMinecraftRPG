package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Broadcast;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 서버에서 멈춘 청크의 폭죽은 터지지 않은 채 계속 빨라져서 충돌 검사만으로 화면을 멈춘다. */
@Mixin(FireworkRocketEntity.class)
abstract class FireworkMixin {
    private static final int LONGEST_FLIGHT = 60;

    @Shadow private int life;

    @Inject(method = "tick", at = @At("HEAD"), cancellable = true)
    private void stopRunaway(CallbackInfo ci) {
        if (life > LONGEST_FLIGHT && Broadcast.active()) ci.cancel();
    }
}
