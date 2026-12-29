package kr.ishs.raibit.broadcast;

import kr.ishs.raibit.display.Clouds;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(CloudRenderer.class)
abstract class CloudRendererMixin implements Clouds {
    @Shadow private CloudRenderer.TextureData texture;

    @Shadow public abstract void markForRebuild();

    @Override
    public void share(CloudRenderer from) {
        texture = ((CloudRendererMixin) (Object) from).texture;
        markForRebuild();
    }
}
