package kr.ishs.raibit.broadcast;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.ishs.raibit.display.Broadcast;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "setLevel", at = @At("HEAD"))
    private void depart(CallbackInfo ci) {
        Broadcast.travel();
    }

    @Inject(method = "setLevel", at = @At("RETURN"))
    private void arrive(CallbackInfo ci) {
        Broadcast.travelling = false;
    }

    @Inject(method = "updateLevelInEngines(Lnet/minecraft/client/multiplayer/ClientLevel;Z)V", at = @At("HEAD"))
    private void leaveWorld(ClientLevel level, boolean stopSound, CallbackInfo ci) {
        Broadcast.stop();
    }

    // 아무도 만지지 않는 PC라서 창이 뒤로 가도 일시 정지 메뉴를 열지 않는다.
    @Inject(method = "pauseIfInactive", at = @At("HEAD"), cancellable = true)
    private void keepPlaying(CallbackInfo ci) {
        if (Broadcast.active()) ci.cancel();
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;animateTick(III)V"))
    private void animateAroundCameras(ClientLevel level, int x, int y, int z, Operation<Void> original) {
        if (Broadcast.onAir())
            Broadcast.eachView(at -> original.call(level, (int) Math.floor(at.x), (int) Math.floor(at.y), (int) Math.floor(at.z)));
        else original.call(level, x, y, z);
    }
}
