package kr.ishs.raibit.broadcast;

import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** 에융실 전용 클라이언트에서는 채팅 검증 안내를 운영자 로그에만 남긴다. */
@Mixin(ToastManager.class)
abstract class BroadcastToastMixin {
    @Inject(method = "addToast", at = @At("HEAD"), cancellable = true)
    private void logChatWarning(Toast toast, CallbackInfo callback) {
        if (toast instanceof SystemToast system
                && system.getToken() == SystemToast.SystemToastId.UNSECURE_SERVER_WARNING) {
            System.getLogger("ishsrpg-display").log(System.Logger.Level.WARNING,
                    "이 서버에서는 대화 메시지를 검증할 수 없습니다.");
            callback.cancel();
        }
    }
}
