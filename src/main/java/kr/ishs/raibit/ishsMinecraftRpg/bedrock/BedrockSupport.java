package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.logging.Logger;

/**
 * 베드락/교육용 에디션 지원의 입구. 나머지 코드는 이 클래스만 쓴다.
 *
 * <p>서버에 floodgate(또는 EduFloodgate) 플러그인이 없으면 모두 자바 플레이어로 보고 아무것도 하지 않는다.
 * 그래서 Geyser 없이 돌리는 서버(테스트 서버 등)에서도 그대로 동작한다.</p>
 */
public final class BedrockSupport {

    private static FloodgateBridge bridge;
    private static Logger logger;
    private static boolean connected;

    private BedrockSupport() {}

    /**
     * floodgate 가 있으면 연결한다. 이 플러그인은 월드보다 먼저(STARTUP) 켜지고 floodgate 는 그 뒤에 켜지므로,
     * 서버 시작이 끝난 뒤(첫 틱)에 부르고, 그 전에 누가 물어보면 그때 연결을 시도한다.
     */
    public static void init(Logger log) {
        logger = log;
        bridge = null;
        connected = false;
        connect();
    }

    private static FloodgateBridge bridge() {
        if (!connected) connect();
        return bridge;
    }

    private static void connect() {
        Logger log = logger != null ? logger : Bukkit.getLogger();
        Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
        if (floodgate == null) {
            connected = true;
            log.info("[Bedrock] floodgate 플러그인이 없어 자바 에디션 전용으로 동작합니다.");
            return;
        }
        if (!floodgate.isEnabled()) return; // 아직 켜지는 중: 다음에 다시 시도
        connected = true;
        try {
            bridge = new FloodgateBridge();
            log.info("[Bedrock] floodgate 연결됨 (" + floodgate.getDescription().getVersion() + "). "
                    + (bridge.supportsEducation()
                        ? "EduFloodgate: 베드락 + 교육용 에디션 지원"
                        : "일반 Floodgate: 베드락 지원 (교육용 에디션은 EduFloodgate 가 필요합니다)"));
        } catch (LinkageError | RuntimeException e) {
            bridge = null;
            log.warning("[Bedrock] floodgate API 를 불러오지 못해 자바 에디션 전용으로 동작합니다: " + e);
        }
    }

    /** floodgate 가 연결되어 있는지 */
    public static boolean isActive() {
        return bridge() != null;
    }

    public static ClientType typeOf(Player p) {
        FloodgateBridge b = bridge();
        if (b == null || p == null) return ClientType.JAVA;
        try {
            return b.type(p);
        } catch (RuntimeException e) {
            return ClientType.JAVA;
        }
    }

    /** 교육용 플레이어의 Microsoft 365 테넌트(학교/기관) ID. 아니면 null */
    public static String tenantOf(Player p) {
        FloodgateBridge b = bridge();
        if (b == null || p == null) return null;
        try {
            return b.tenant(p);
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** 이름 접두사들 (Floodgate 실제 값 + config.yml 의 기본값) */
    public static List<String> namePrefixes() {
        Set<String> out = new LinkedHashSet<>();
        FloodgateBridge b = bridge();
        if (b != null) {
            String p = b.playerPrefix();
            if (p != null && !p.isEmpty()) out.add(p);
        }
        out.addAll(BedrockConfig.namePrefixes);
        return new ArrayList<>(out);
    }

    /**
     * 로그인 창을 띄운다. 응답은 메인 스레드에서 onSubmit/onClose 로 전달된다.
     * @return 창을 보냈으면 true (자바 플레이어이거나 floodgate 가 없으면 false)
     */
    public static boolean sendLoginForm(Plugin plugin, Player p, LoginFormText text,
                                        BiConsumer<String, String> onSubmit, Runnable onClose) {
        FloodgateBridge b = bridge();
        if (b == null || !typeOf(p).isBedrockFamily()) return false;
        try {
            return b.sendLoginForm(p, text,
                    (id, pw) -> Bukkit.getScheduler().runTask(plugin, () -> onSubmit.accept(id, pw)),
                    () -> Bukkit.getScheduler().runTask(plugin, onClose));
        } catch (RuntimeException | LinkageError e) {
            plugin.getLogger().warning("[Bedrock] 로그인 창을 보내지 못했습니다 (" + p.getName() + "): " + e);
            return false;
        }
    }

    /** 관리자 명령용: 이름으로 접속 중인 플레이어 찾기. 베드락/교육용 접두사를 빼고 입력해도 찾는다 */
    public static Player findOnline(String name) {
        Player exact = Bukkit.getPlayerExact(name);
        if (exact != null) return exact;
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
        String found = PlayerNames.resolve(name, names, namePrefixes());
        return found == null ? null : Bukkit.getPlayerExact(found);
    }

    /** 관리자 명령용 Tab 자동완성 */
    public static List<String> completeOnline(String typed) {
        List<String> names = new ArrayList<>();
        for (Player p : Bukkit.getOnlinePlayers()) names.add(p.getName());
        return PlayerNames.complete(typed, names, namePrefixes());
    }
}
