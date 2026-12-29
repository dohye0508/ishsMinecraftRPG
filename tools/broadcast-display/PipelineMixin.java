package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Broadcast;
import net.irisshaders.iris.pipeline.PipelineManager;
import net.irisshaders.iris.shaderpack.materialmap.NamespacedId;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 양쪽 화면이 셰이더 버퍼를 따로 써서 크기를 다시 맞추거나 이전 프레임이 섞이지 않게 한다. */
@Mixin(value = PipelineManager.class, remap = false)
abstract class PipelineMixin {
    @ModifyArg(method = "preparePipeline", index = 0, at = {
            @At(value = "INVOKE", target = "Ljava/util/Map;containsKey(Ljava/lang/Object;)Z"),
            @At(value = "INVOKE", target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"),
            @At(value = "INVOKE", target = "Ljava/util/Map;get(Ljava/lang/Object;)Ljava/lang/Object;")})
    private Object perPane(Object dimension) {
        if (!Broadcast.inPane()) return dimension;
        var id = (NamespacedId) dimension;
        return new NamespacedId(id.getNamespace(), id.getName() + "/" + Broadcast.pane);
    }

    // 야생에 다녀올 때마다 같은 셰이더를 1초 넘게 다시 만들지 않는다.
    @Inject(method = "destroyPipeline", at = @At("HEAD"), cancellable = true)
    private void keepWhileTravelling(CallbackInfo ci) {
        if (Broadcast.travelling) ci.cancel();
    }
}
