package kr.ishs.raibit.broadcast;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import kr.ishs.raibit.display.Broadcast;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.map.ChunkTracker;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = SodiumWorldRenderer.class, remap = false)
abstract class TerrainMixin {
    @Shadow private int renderDistance;
    @Unique private int generation;

    @Shadow public abstract void reload();

    @Unique
    private SodiumWorldRenderer self() {
        return (SodiumWorldRenderer) (Object) this;
    }

    @Inject(method = "initRenderer", at = @At("TAIL"))
    private void built(CallbackInfo ci) {
        generation = Broadcast.generation;
    }

    // 화면 칸이 바뀔 때마다 렌더러가 지형을 다시 만들려고 하지만 설정이 그대로면 필요 없다.
    @Inject(method = "reload", at = @At("HEAD"), cancellable = true)
    private void keepMeshes(CallbackInfo ci) {
        if (Broadcast.active() && generation == Broadcast.generation
                && renderDistance == Minecraft.getInstance().options.getEffectiveRenderDistance()) ci.cancel();
    }

    @Inject(method = "setupTerrain", at = @At("HEAD"))
    private void catchUp(CallbackInfo ci) {
        if (Broadcast.active() && generation != Broadcast.generation) reload();
    }

    @Inject(method = "scheduleRebuildForChunk", at = @At("HEAD"))
    private void shareChange(int x, int y, int z, boolean important, CallbackInfo ci) {
        Broadcast.mirror(self(), other -> other.scheduleRebuildForChunk(x, y, z, important));
    }

    @WrapOperation(method = "processChunkEvents", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/map/ChunkTracker;forEachEvent(Lnet/caffeinemc/mods/sodium/client/render/chunk/map/ChunkTracker$ChunkEventHandler;Lnet/caffeinemc/mods/sodium/client/render/chunk/map/ChunkTracker$ChunkEventHandler;)V"))
    private void shareChunks(ChunkTracker tracker, ChunkTracker.ChunkEventHandler load,
                             ChunkTracker.ChunkEventHandler unload, Operation<Void> original) {
        original.call(tracker, (ChunkTracker.ChunkEventHandler) (x, z) -> {
            load.apply(x, z);
            Broadcast.mirror(self(), other -> ((TerrainAccess) other).sections().onChunkAdded(x, z));
        }, (ChunkTracker.ChunkEventHandler) (x, z) -> {
            unload.apply(x, z);
            Broadcast.mirror(self(), other -> ((TerrainAccess) other).sections().onChunkRemoved(x, z));
        });
    }
}
