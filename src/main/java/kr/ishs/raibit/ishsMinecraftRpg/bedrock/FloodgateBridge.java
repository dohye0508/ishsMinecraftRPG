package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

import org.bukkit.entity.Player;
import org.geysermc.cumulus.form.CustomForm;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.floodgate.api.player.FloodgatePlayer;

import java.lang.reflect.Method;
import java.util.function.BiConsumer;

/**
 * Floodgate(EduFloodgate) API 를 직접 부르는 유일한 클래스.
 * floodgate 플러그인이 서버에 있을 때만 만들어지므로, 없으면 이 클래스는 아예 불러오지 않는다.
 *
 * <p>교육용 에디션 정보(isEducationPlayer, getTenantId)는 EduFloodgate 에만 있는 메서드라
 * 일반 Floodgate 에서도 동작하도록 리플렉션으로 부른다. 일반 Floodgate 면 모두 베드락으로 본다.</p>
 */
final class FloodgateBridge {

    private final FloodgateApi api;
    private final Method isEducation;
    private final Method tenantId;

    FloodgateBridge() {
        this.api = FloodgateApi.getInstance();
        this.isEducation = find("isEducationPlayer");
        this.tenantId = find("getTenantId");
    }

    private static Method find(String name) {
        try {
            return FloodgatePlayer.class.getMethod(name);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /** EduFloodgate 인지 (교육용 에디션 정보를 줄 수 있는지) */
    boolean supportsEducation() {
        return isEducation != null;
    }

    String playerPrefix() {
        try {
            return api.getPlayerPrefix();
        } catch (RuntimeException e) {
            return null;
        }
    }

    ClientType type(Player p) {
        FloodgatePlayer fp = api.getPlayer(p.getUniqueId());
        if (fp == null) return ClientType.JAVA;
        if (isEducation != null) {
            try {
                if (Boolean.TRUE.equals(isEducation.invoke(fp))) return ClientType.EDUCATION;
            } catch (ReflectiveOperationException | RuntimeException ignored) {
                // 알 수 없으면 베드락으로 본다
            }
        }
        return ClientType.BEDROCK;
    }

    String tenant(Player p) {
        FloodgatePlayer fp = api.getPlayer(p.getUniqueId());
        if (fp == null || tenantId == null) return null;
        try {
            Object v = tenantId.invoke(fp);
            return v == null ? null : v.toString();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * 아이디/비밀번호 입력 창을 띄운다. 응답은 Geyser 쪽 스레드에서 오므로 받는 쪽이 메인 스레드로 넘겨야 한다.
     * @return 창을 보냈으면 true
     */
    boolean sendLoginForm(Player p, LoginFormText text, BiConsumer<String, String> onSubmit, Runnable onClose) {
        CustomForm form = CustomForm.builder()
                .title(text.title())
                .label(text.intro())
                .input(text.idLabel(), text.idHint())
                .input(text.passwordLabel(), text.passwordHint())
                .validResultHandler(response -> {
                    // 0번은 안내 문구(label), 1번 아이디, 2번 비밀번호
                    String id = response.asInput(1);
                    String pw = response.asInput(2);
                    onSubmit.accept(id == null ? "" : id, pw == null ? "" : pw);
                })
                .closedOrInvalidResultHandler(onClose)
                .build();
        return api.sendForm(p.getUniqueId(), form);
    }
}
