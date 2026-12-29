package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Broadcast;
import net.irisshaders.iris.gl.uniform.FloatSupplier;
import net.irisshaders.iris.uniforms.SystemTimeUniforms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** 셰이더는 지난 프레임과의 시간 차이만큼 눈을 천천히 적응시킨다. 장면이 바뀐 첫 프레임에는 한 번에 맞춘다. */
@Mixin(value = SystemTimeUniforms.class, remap = false)
abstract class ExposureMixin {
    private static final float LONG_ENOUGH = 5;

    @ModifyArg(method = "addSystemTimeUniforms", index = 2, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/irisshaders/iris/gl/uniform/UniformHolder;uniform1f(Lnet/irisshaders/iris/gl/uniform/UniformUpdateFrequency;Ljava/lang/String;Lnet/irisshaders/iris/gl/uniform/FloatSupplier;)Lnet/irisshaders/iris/gl/uniform/UniformHolder;"))
    private static FloatSupplier adaptAtOnce(FloatSupplier frameTime) {
        return () -> Broadcast.cut ? LONG_ENOUGH : frameTime.getAsFloat();
    }
}
