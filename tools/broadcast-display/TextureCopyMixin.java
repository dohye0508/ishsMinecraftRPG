package kr.ishs.raibit.broadcast;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.opengl.DirectStateAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** 게임의 OpenGL 복사는 끝 좌표 자리에 너비를 넘겨서 0이 아닌 위치에는 아무것도 붙이지 못한다. */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlCommandEncoder")
abstract class TextureCopyMixin {
    @WrapOperation(method = "copyTextureToTexture", at = @At(value = "INVOKE",
            target = "Lcom/mojang/blaze3d/opengl/DirectStateAccess;blitFrameBuffers(IIIIIIIIIIII)V"))
    private void copyWholeArea(DirectStateAccess gl, int from, int to, int fromX, int fromY, int width, int height,
                               int toX, int toY, int sameWidth, int sameHeight, int mask, int filter,
                               Operation<Void> original) {
        original.call(gl, from, to, fromX, fromY, fromX + width, fromY + height,
                toX, toY, toX + width, toY + height, mask, filter);
    }
}
