package kr.ishs.raibit.broadcast;

import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** 소듐이 월드 렌더러에 붙인 지형을 장면마다 바꿔 끼운다. */
@Mixin(value = LevelRenderer.class, priority = 2000)
public interface LevelRendererAccess {
    @Dynamic @Accessor("renderer") SodiumWorldRenderer terrain();

    @Dynamic @Accessor("renderer") void terrain(SodiumWorldRenderer terrain);
}
