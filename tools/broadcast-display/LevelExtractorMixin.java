package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Broadcast;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelExtractor.class)
abstract class LevelExtractorMixin {
    @Inject(method = "allChanged", at = @At("HEAD"))
    private void rebuildEveryTerrain(CallbackInfo ci) {
        if (!Broadcast.inPane()) Broadcast.generation++;
    }
}
