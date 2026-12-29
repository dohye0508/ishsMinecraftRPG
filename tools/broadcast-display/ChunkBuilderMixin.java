package kr.ishs.raibit.broadcast;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import kr.ishs.raibit.display.Broadcast;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.executor.ChunkBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 지형 세 벌의 작업 스레드가 화면을 그리는 스레드의 코어를 빼앗지 않게 나눈다. */
@Mixin(value = ChunkBuilder.class, remap = false)
abstract class ChunkBuilderMixin {
    @ModifyReturnValue(method = "getThreadCount", at = @At("RETURN"))
    private static int shareCores(int count) {
        if (!Broadcast.active()) return count;
        return Math.clamp((Runtime.getRuntime().availableProcessors() - 4) / 3, 1, count);
    }
}
