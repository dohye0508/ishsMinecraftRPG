package kr.ishs.raibit.broadcast;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.ishs.raibit.display.Broadcast;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientLevel.class)
abstract class ClientLevelMixin {
    /** 오른쪽 카메라 근처의 입자도 만든다. */
    @WrapOperation(method = "doAddParticle", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/phys/Vec3;distanceToSqr(DDD)D"))
    private double nearEitherCamera(Vec3 camera, double x, double y, double z, Operation<Double> original) {
        return Broadcast.near(x, y, z, 1024) ? 0 : original.call(camera, x, y, z);
    }
}
