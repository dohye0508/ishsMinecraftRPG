package kr.ishs.raibit.broadcast;

import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Camera.class)
public interface CameraAccess {
    @Accessor("eyeHeight") void eyeHeight(float height);

    @Accessor("eyeHeightOld") void eyeHeightOld(float height);
}
