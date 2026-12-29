package kr.ishs.raibit.broadcast;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface MinecraftAccess {
    @Mutable @Accessor("gameRenderer") void gameRenderer(GameRenderer renderer);

    @Mutable @Accessor("levelRenderer") void levelRenderer(LevelRenderer renderer);

    @Mutable @Accessor("levelExtractor") void levelExtractor(LevelExtractor extractor);
}
