package kr.ishs.raibit.ishsMinecraftRpg.auth;

import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.ClientType;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.LoginFormText;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.PlayerNames;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * 플레이어 인증 상태 및 데이터를 전역적으로 관리합니다.
 * 인증 사용 여부, 대기소 위치, 실패 허용 횟수, 게임모드, 테스트 계정은 config.yml(MapConfig), 문구는 messages.yml 에서 온다.
 */
public class AuthManager {

    /** 현재 인증 진행 중인 플레이어들의 단계 */
    public enum AuthStep {
        WAITING_ID,       // 학번(아이디) 입력 대기
        WAITING_PASSWORD, // 비밀번호 입력 대기
        VERIFYING,        // 리로스쿨 응답 대기
        AUTHENTICATED,    // 인증 완료
        FAILED            // 인증 실패 (재시도 가능)
    }

    private enum LoginSource { RIRO, REMEMBERED, TEST, EDUCATION }

    /** 인증 직후 비밀번호 중복 입력이 전체 채팅으로 새는 것을 막는 대기 시간 */
    static final long POST_AUTH_CHAT_COOLDOWN_MS = 3_000L;

    private final IshsMinecraftRpg plugin;
    private final RiroSchoolAuth riroAuth;
    /** 리로스쿨 HTTP 요청 전용 유한 스레드풀 (동시 접속 폭주 시 Bukkit 공용 비동기 풀 고갈 방지) */
    private final ExecutorService authExecutor = new ThreadPoolExecutor(
            2, 12, 60L, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(256),
            r -> {
                Thread t = new Thread(r, "ishsrpg-riro-auth");
                t.setDaemon(true);
                return t;
            },
            new ThreadPoolExecutor.AbortPolicy());

    /** UUID → 인증 완료된 데이터 */
    private final Map<UUID, PlayerAuthData> authenticatedPlayers = new ConcurrentHashMap<>();

    /** UUID → 현재 인증 단계 */
    private final Map<UUID, AuthStep> authSteps = new ConcurrentHashMap<>();

    /** UUID → 입력한 아이디 (비밀번호 입력 대기 단계에서 임시 보관) */
    private final Map<UUID, String> pendingUserId = new ConcurrentHashMap<>();

    /** UUID / IP 단위 시간 기반 로그인 실패 제한기 (재접속해도 초기화되지 않음) */
    private final AuthRateLimiter rateLimiter = new AuthRateLimiter();

    /** 현재 미인증 상태인 플레이어 닉네임(소문자) — Log4j2 명령어 로그 필터용 */
    private final Set<String> unauthenticatedNames = ConcurrentHashMap.newKeySet();

    /** UUID → 인증 직후 채팅 제한 해제 시각(밀리초) */
    private final Map<UUID, Long> recentAuthTime = new ConcurrentHashMap<>();

    /** 로그인하지 않고 닫힌 창을 저절로 다시 띄우는 횟수. 느린 기기에서는 창이 떠 보지도 못하고 닫히는 일이 있다 */
    static final int MAX_AUTO_REOPEN = 2;

    /** UUID → 닫힌 로그인 창을 저절로 다시 띄운 횟수 */
    private final Map<UUID, Integer> formReopens = new ConcurrentHashMap<>();

    private final NamespacedKey returnWorld;
    private final NamespacedKey returnPosition;
    private final NamespacedKey rememberedLogin;

    public AuthManager(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
        this.riroAuth = new RiroSchoolAuth(plugin.getLogger());
        returnWorld = new NamespacedKey(plugin, "auth_return_world");
        returnPosition = new NamespacedKey(plugin, "auth_return_position");
        rememberedLogin = new NamespacedKey(plugin, "riro_login_v1");
    }

    public void shutdown() {
        authExecutor.shutdownNow();
    }

    /** § 색상 코드가 들어 있는 문구를 채팅/퇴장 화면용 Component 로 바꿉니다. */
    public static Component legacy(String text) {
        return LegacyComponentSerializer.legacySection().deserialize(text);
    }

    /** 플레이어가 서버에 접속했을 때 초기화 */
    public void startAuth(Player player) {
        UUID uuid = player.getUniqueId();

        // 인증 비활성화 시 대기소 이동 없이 바로 인증 완료 처리
        if (!MapConfig.authEnabled) {
            authSteps.put(uuid, AuthStep.AUTHENTICATED);
            unauthenticatedNames.remove(player.getName().toLowerCase(Locale.ROOT));
            if (player.getPersistentDataContainer().has(returnWorld)) {
                restoreLocation(player);
                player.setGameMode(MapConfig.authGameModeAfter);
            }
            plugin.festival().afterAuth(player);
            return;
        }

        if (authSteps.get(uuid) == AuthStep.VERIFYING) {
            Messages.send(player, "auth.connecting");
            return;
        }
        authSteps.put(uuid, AuthStep.WAITING_ID);
        unauthenticatedNames.add(player.getName().toLowerCase(Locale.ROOT));
        pendingUserId.remove(uuid);
        formReopens.remove(uuid);

        PersistentDataContainer saved = player.getPersistentDataContainer();
        ClientType type = BedrockSupport.typeOf(player);
        String tenant = BedrockSupport.tenantOf(player);
        boolean trusted = BedrockConfig.maySkipLogin(type, tenant);
        RememberedLogin account = accountFor(player, type, tenant);
        if (!trusted && account != null && saved.has(rememberedLogin)) {
            PlayerAuthData data = readLogin(saved, account, player.getName());
            if (data != null) {
                onAuthSuccess(player, data, LoginSource.REMEMBERED);
                return;
            }
            forgetLogin(player);
        }

        // 대기 중 연결이 끊기거나 서버를 재시작해도 첫 접속 때의 복귀 지점을 유지한다.
        Location loc = player.getLocation();
        boolean inLobby = FestivalGame.isMain(loc.getWorld())
                && Math.abs(loc.getX() - MapConfig.authX) <= MapConfig.authLockHalf
                && Math.abs(loc.getZ() - MapConfig.authZ) <= MapConfig.authLockHalf;
        if (player.hasPlayedBefore() && !inLobby && !saved.has(returnWorld)) {
            saved.set(returnWorld, PersistentDataType.STRING, loc.getWorld().getKey().toString());
            saved.set(returnPosition, PersistentDataType.LIST.doubles(),
                    List.of(loc.getX(), loc.getY(), loc.getZ(), (double) loc.getYaw(), (double) loc.getPitch()));
        }

        // 로그인 전 대기소로 이동 및 게임모드 변경
        player.teleport(MapConfig.authLocation(FestivalGame.mainWorld()));
        player.setGameMode(MapConfig.authGameModeWaiting);

        // 교육용 에디션: 믿을 수 있는 학교 계정(config.yml 의 bedrock.education)이면 리로스쿨 로그인을 건너뛴다
        if (type == ClientType.EDUCATION) {
            // 운영자가 config.yml 의 bedrock.education.trusted-tenants 에 넣을 학교 테넌트 ID 를 확인할 수 있게 남긴다
            plugin.getLogger().info("[Bedrock] 교육용 에디션 접속: " + player.getName() + " (tenant " + tenant + ")");
        }
        if (trusted) {
            authenticateEducation(player);
            return;
        }

        long lockedMs = rateLimiter.lockedRemainingMs(uuid, ipOf(player));
        if (lockedMs > 0) {
            Messages.send(player, "auth.locked-out", "seconds", (lockedMs + 999) / 1000);
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> player.kick(legacy(Messages.get("auth.kick-too-many"))), 60L);
            return;
        }

        if (type.isBedrockFamily() && BedrockConfig.loginForm) {
            Messages.send(player, "auth.prompt-form");
            plugin.getServer().getScheduler().runTaskLater(plugin, () -> openLoginForm(player),
                    BedrockConfig.loginFormDelayTicks);
        } else {
            Messages.send(player, "auth.prompt");
        }
    }

    /**
     * 베드락/교육용 플레이어에게 아이디/비밀번호 입력 창을 띄운다. 창을 닫으면 채팅이나 /인증 으로 다시 할 수 있다.
     * @return 창을 띄웠으면 true
     */
    public boolean openLoginForm(Player player) {
        UUID uuid = player.getUniqueId();
        AuthStep step = authSteps.get(uuid);
        if (!player.isOnline() || step == null || step == AuthStep.AUTHENTICATED || step == AuthStep.VERIFYING
                || rateLimiter.lockedRemainingMs(uuid, ipOf(player)) > 0) {
            return false;
        }
        LoginFormText text = new LoginFormText(
                Messages.get("auth.form.title"), Messages.get("auth.form.intro"),
                Messages.get("auth.form.id"), Messages.get("auth.form.id-hint"),
                Messages.get("auth.form.password"), Messages.get("auth.form.password-hint"));
        long sentAt = System.currentTimeMillis();
        boolean sent = BedrockSupport.sendLoginForm(plugin, player, text,
                (id, pw) -> {
                    logForm(player, "제출", sentAt);
                    AuthStep now = authSteps.get(uuid);
                    if (!player.isOnline() || now == null || now == AuthStep.AUTHENTICATED || now == AuthStep.VERIFYING) return;
                    if (id.isBlank() || pw.isBlank()) {
                        Messages.send(player, "auth.form.empty");
                        openLoginForm(player);
                        return;
                    }
                    submitCredentials(player, id.trim(), pw);
                },
                () -> {
                    logForm(player, "닫힘", sentAt);
                    AuthStep now = authSteps.get(uuid);
                    if (!player.isOnline() || now == null || now == AuthStep.AUTHENTICATED || now == AuthStep.VERIFYING) return;
                    int reopened = formReopens.getOrDefault(uuid, 0);
                    if (shouldReopen(now, reopened)) {
                        formReopens.put(uuid, reopened + 1);
                        plugin.getServer().getScheduler().runTaskLater(plugin, () -> {
                            // 그 사이 채팅으로 아이디를 입력하기 시작했으면 방해하지 않는다
                            if (authSteps.get(uuid) == AuthStep.WAITING_ID) openLoginForm(player);
                        }, 40L);
                    } else {
                        Messages.send(player, "auth.form.closed");
                    }
                });
        if (sent) {
            plugin.getLogger().info("[Bedrock] 로그인 창 보냄: " + player.getName());
        } else {
            Messages.send(player, "auth.prompt");
        }
        return sent;
    }

    /** 닫힌 로그인 창을 저절로 다시 띄울지. 채팅으로 입력하는 중이거나 이미 여러 번 띄웠으면 그대로 둔다 */
    static boolean shouldReopen(AuthStep step, int reopened) {
        return step == AuthStep.WAITING_ID && reopened < MAX_AUTO_REOPEN;
    }

    private void logForm(Player player, String what, long sentAt) {
        plugin.getLogger().info("[Bedrock] 로그인 창 " + what + ": " + player.getName()
                + " (" + (System.currentTimeMillis() - sentAt) + "ms)");
    }

    /**
     * /인증: 이미 인증 대기 중인 베드락/교육용 플레이어면 대기소로 다시 옮기지 않고 창만 바로 다시 띄운다.
     * @return 창을 띄우기로 했으면 true
     */
    public boolean reopenLoginForm(Player player) {
        UUID uuid = player.getUniqueId();
        AuthStep step = authSteps.get(uuid);
        if (!BedrockConfig.loginForm || step == null || step == AuthStep.AUTHENTICATED || step == AuthStep.VERIFYING
                || !BedrockSupport.typeOf(player).isBedrockFamily()) {
            return false;
        }
        pendingUserId.remove(uuid);
        formReopens.remove(uuid);
        authSteps.put(uuid, AuthStep.WAITING_ID);
        // 채팅 화면이 닫힌 뒤에 띄운다. 다른 화면이 열려 있으면 베드락이 창을 버린다
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> openLoginForm(player), 10L);
        return true;
    }

    private RememberedLogin accountFor(Player player, ClientType type, String tenant) {
        return RememberedLogin.forAccount(MapConfig.rememberLogin, plugin.getServer().getOnlineMode(),
                player.getUniqueId(), type, tenant);
    }

    private PlayerAuthData readLogin(PersistentDataContainer saved, RememberedLogin account, String name) {
        try {
            return account.restore(saved.get(rememberedLogin, PersistentDataType.LIST.strings()), name);
        } catch (IllegalArgumentException | ClassCastException invalidProfile) {
            return null;
        }
    }

    boolean forgetLogin(Player player) {
        PersistentDataContainer saved = player.getPersistentDataContainer();
        if (!saved.has(rememberedLogin)) return false;
        saved.remove(rememberedLogin);
        return true;
    }

    /** 교육용 에디션 학교 계정 자동 인증 (리로스쿨 대신 Microsoft 365 학교 계정을 믿는다) */
    private void authenticateEducation(Player player) {
        String display = PlayerNames.strip(player.getName(), BedrockSupport.namePrefixes());
        PlayerAuthData data = new PlayerAuthData(player.getName(), display,
                Messages.get("auth.education.student-id"), Messages.get("auth.education.generation"), true);
        plugin.getLogger().info("[Auth] 교육용 에디션 학교 계정으로 인증: " + player.getName());
        Messages.send(player, "auth.education.trusted");
        onAuthSuccess(player, data, LoginSource.EDUCATION);
    }

    /** 플레이어 채팅 입력 처리 */
    public boolean onChat(Player player, String message) {
        UUID uuid = player.getUniqueId();
        AuthStep step = authSteps.get(uuid);

        if (step == null || step == AuthStep.AUTHENTICATED) return false; // 인증 완료된 경우 일반 채팅 허용

        // 인증 실패 횟수 / 잠금 확인
        long lockedMs = rateLimiter.lockedRemainingMs(uuid, ipOf(player));
        if (lockedMs > 0) {
            Messages.send(player, "auth.locked-out", "seconds", (lockedMs + 999) / 1000);
            plugin.getServer().getScheduler().runTask(plugin,
                    () -> player.kick(legacy(Messages.get("auth.kick-too-many"))));
            return true;
        }

        switch (step) {
            case WAITING_ID -> {
                pendingUserId.put(uuid, message.trim());
                authSteps.put(uuid, AuthStep.WAITING_PASSWORD);
                Messages.send(player, "auth.ask-password");
            }
            case WAITING_PASSWORD -> {
                String userId = pendingUserId.remove(uuid);
                submitCredentials(player, userId, message.trim());
            }
            case FAILED -> {
                // 재시도: 다시 WAITING_ID로
                authSteps.put(uuid, AuthStep.WAITING_ID);
                pendingUserId.put(uuid, message.trim());
                authSteps.put(uuid, AuthStep.WAITING_PASSWORD);
                Messages.send(player, "auth.ask-password-retry");
            }
            default -> {} // AUTHENTICATED는 위에서 이미 처리됨
        }

        return true; // 인증 과정 중 채팅은 차단
    }

    /**
     * 아이디/비밀번호로 리로스쿨 인증을 시작한다. 채팅 입력과 베드락 로그인 창이 함께 쓴다. 메인 스레드에서 부른다.
     */
    public void submitCredentials(Player player, String userId, String password) {
        UUID uuid = player.getUniqueId();
        String ip = ipOf(player);
        long lockedMs = rateLimiter.lockedRemainingMs(uuid, ip);
        if (lockedMs > 0) {
            Messages.send(player, "auth.locked-out", "seconds", (lockedMs + 999) / 1000);
            player.kick(legacy(Messages.get("auth.kick-too-many")));
            return;
        }
        pendingUserId.remove(uuid);
        authSteps.put(uuid, AuthStep.VERIFYING);
        Messages.send(player, "auth.connecting");

        // 전용 유한 스레드풀에서 비동기로 HTTP 요청 (메인 스레드 및 Bukkit 공용 비동기 풀 블로킹 방지)
        try {
            authExecutor.execute(() -> {
                RiroLoginResult result;
                boolean testAccount = MapConfig.testAccountEnabled
                        && MapConfig.testAccountId.equals(userId)
                        && MapConfig.testAccountPassword.equals(password);
                if (testAccount) {
                    // 계정이 없는 사람(테스트용)을 위한 임시 계정. config.yml 의 auth.test-account 로 켜고 끈다.
                    plugin.getLogger().warning("[Auth] 테스트 계정으로 인증되었습니다: " + player.getName());
                    result = RiroLoginResult.success(new PlayerAuthData(player.getName(), MapConfig.testAccountName,
                            MapConfig.testAccountStudentId, MapConfig.testAccountGeneration, true));
                } else {
                    result = riroAuth.login(player.getName(), userId, password);
                }

                // 결과 처리는 메인 스레드에서
                plugin.getServer().getScheduler().runTask(plugin, () -> {
                    if (result.countsAsFailedAttempt()) {
                        int fails = rateLimiter.recordFailure(uuid, ip, MapConfig.authMaxFail);
                        long remainingLockMs = rateLimiter.lockedRemainingMs(uuid, ip);
                        if (!player.isOnline() || plugin.getServer().getPlayer(uuid) != player
                                || authSteps.get(uuid) != AuthStep.VERIFYING) return;
                        authSteps.put(uuid, AuthStep.WAITING_ID);
                        if (remainingLockMs > 0 && fails < MapConfig.authMaxFail) {
                            Messages.send(player, "auth.locked-out", "seconds", (remainingLockMs + 999) / 1000);
                            plugin.getServer().getScheduler().runTaskLater(plugin,
                                    () -> player.kick(legacy(Messages.get("auth.kick-too-many"))), 60L);
                        } else {
                            onAuthFailed(player, fails);
                            if (remainingLockMs <= 0 && fails < MapConfig.authMaxFail) reopenFormLater(player);
                        }
                        return;
                    }
                    if (!player.isOnline() || plugin.getServer().getPlayer(uuid) != player
                            || authSteps.get(uuid) != AuthStep.VERIFYING) return;
                    if (result.isSuccess()) {
                        onAuthSuccess(player, result.getData(), testAccount ? LoginSource.TEST : LoginSource.RIRO);
                    } else {
                        // 서버 쪽 네트워크/응답 문제: 플레이어 잘못이 아니므로 실패 횟수를 깎지 않는다
                        authSteps.put(uuid, AuthStep.WAITING_ID);
                        onAuthUnavailable(player, result.getStatus());
                        reopenFormLater(player);
                    }
                });
            });
        } catch (RejectedExecutionException rejected) {
            authSteps.put(uuid, AuthStep.WAITING_ID);
            onAuthUnavailable(player, RiroLoginResult.Status.CONNECTION_FAILED);
            reopenFormLater(player);
        }
    }

    /** 실패 안내를 읽을 시간을 준 뒤 베드락/교육용 플레이어에게 로그인 창을 다시 띄운다 */
    private void reopenFormLater(Player player) {
        if (!BedrockConfig.loginForm || !BedrockSupport.typeOf(player).isBedrockFamily()) return;
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> openLoginForm(player), 60L);
    }

    private void onAuthSuccess(Player player, PlayerAuthData data, LoginSource source) {
        UUID uuid = player.getUniqueId();
        PersistentDataContainer saved = player.getPersistentDataContainer();
        if (source == LoginSource.RIRO) {
            RememberedLogin account = accountFor(player, BedrockSupport.typeOf(player), BedrockSupport.tenantOf(player));
            if (account != null) saved.set(rememberedLogin, PersistentDataType.LIST.strings(), account.encode(data));
            else forgetLogin(player);
        }
        authenticatedPlayers.put(uuid, data);
        authSteps.put(uuid, AuthStep.AUTHENTICATED);
        unauthenticatedNames.remove(player.getName().toLowerCase(Locale.ROOT));
        rateLimiter.recordSuccess(uuid);
        if (source == LoginSource.RIRO || source == LoginSource.TEST) {
            recentAuthTime.put(uuid, System.currentTimeMillis() + POST_AUTH_CHAT_COOLDOWN_MS);
        }
        Messages.send(player, "auth.success-header");
        Messages.send(player, data.isStudent() ? "auth.success-student" : "auth.success-teacher",
                "name", data.getRealName(), "id", data.getStudentId(), "generation", data.getGeneration());
        Messages.send(player, "auth.success-footer");
        if (source == LoginSource.REMEMBERED || (source == LoginSource.RIRO && saved.has(rememberedLogin))) {
            Messages.send(player, "auth.remembered");
        }

        // 인증 완료된 플레이어와 콘솔에만 입장 알림 전송 (실명 미노출)
        broadcastAuthenticated(legacy(entryText(true, data, player.getName(), clubOf(player))), null);

        // 자동 로그인은 대기소를 거치지 않으므로 현재 위치를 유지한다.
        if (source != LoginSource.REMEMBERED || saved.has(returnWorld)) restoreLocation(player);

        // 로그인 성공 시 게임모드 변경 (config.yml 의 auth.gamemode.after)
        player.setGameMode(MapConfig.authGameModeAfter);
        plugin.festival().afterAuth(player);

        plugin.pictureGuide().afterLogin(player); // 처음 온 사람은 그림 안내부터 보고, 그다음 offerClub
    }

    /** 아직 동아리가 없는 사람에게 동아리 선택 창을 띄운다 */
    public void offerClub(Player player) {
        if (!player.isOnline() || !isAuthenticated(player)) return;
        kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData rpgData = kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager.getInstance().getPlayerData(player);
        if (rpgData != null && !rpgData.hasClub() && !MapConfig.clubFree(player.getName())) {
            kr.ishs.raibit.ishsMinecraftRpg.player.ClubGUI.openClubGUI(player);
        }
    }

    /** 입장·퇴장 알림 문구. 학생은 학번과 동아리까지 보여 준다. */
    static String entryText(boolean join, PlayerAuthData data, String playerName, String clubId) {
        if (!data.isStudent()) return Messages.get(join ? "auth.join-teacher" : "auth.quit-teacher", "player", playerName);
        return Messages.get(join ? "auth.join-student" : "auth.quit-student",
                "player", playerName, "id", data.getStudentId(), "club", ClubConfig.label(clubId));
    }

    static String clubOf(Player player) {
        PlayerData rpgData = PlayerManager.getInstance().getPlayerData(player);
        return rpgData == null ? null : rpgData.getClub();
    }

    /** 인증 완료된 온라인 플레이어와 콘솔에만 알림을 보낸다. */
    public void broadcastAuthenticated(Component message, UUID excludeUuid) {
        for (Player p : plugin.getServer().getOnlinePlayers()) {
            if (isAuthenticated(p) && !p.getUniqueId().equals(excludeUuid)) {
                p.sendMessage(message);
            }
        }
        plugin.getServer().getConsoleSender().sendMessage(message);
    }

    private void restoreLocation(Player player) {
        PersistentDataContainer saved = player.getPersistentDataContainer();
        String name = saved.get(returnWorld, PersistentDataType.STRING);
        NamespacedKey key = name == null ? null : NamespacedKey.fromString(name);
        World world = key == null ? null : plugin.getServer().getWorld(key);
        List<Double> point = saved.get(returnPosition, PersistentDataType.LIST.doubles());
        Location target = MapConfig.firstSpawnLocation(FestivalGame.mainWorld());
        if (world != null && point != null && point.size() == 5) {
            target = new Location(world, point.get(0), point.get(1), point.get(2),
                    point.get(3).floatValue(), point.get(4).floatValue());
        }
        if (player.teleport(target)) {
            saved.remove(returnWorld);
            saved.remove(returnPosition);
        }
    }

    private void onAuthFailed(Player player, int failCount) {
        int remaining = MapConfig.authMaxFail - failCount;
        Messages.send(player, "auth.failed-header");
        if (remaining > 0) {
            Messages.send(player, "auth.failed-retry", "remaining", remaining);
        } else {
            Messages.send(player, "auth.failed-final");
            plugin.getServer().getScheduler().runTaskLater(plugin,
                    () -> player.kick(legacy(Messages.get("auth.kick-failed"))), 60L);
        }
        Messages.send(player, "auth.failed-footer");
    }

    /** 계정 정보와 무관한 실패(네트워크 차단, 예상 밖 응답, 연결 실패) 안내. 실패 횟수는 그대로 둔다. */
    private void onAuthUnavailable(Player player, RiroLoginResult.Status status) {
        switch (status) {
            case NETWORK_BLOCKED -> Messages.send(player, "auth.unavailable-blocked");
            case CONNECTION_FAILED -> Messages.send(player, "auth.unavailable-connection");
            default -> Messages.send(player, "auth.unavailable-unexpected");
        }
        Messages.send(player, "auth.unavailable-retry");
    }

    /** 플레이어가 서버를 떠날 때 정리 (실패 제한 기록은 재접속 우회 방지를 위해 유지) */
    public void onLeave(Player player) {
        UUID uuid = player.getUniqueId();
        authSteps.remove(uuid);
        pendingUserId.remove(uuid);
        formReopens.remove(uuid);
        authenticatedPlayers.remove(uuid);
        recentAuthTime.remove(uuid);
        unauthenticatedNames.remove(player.getName().toLowerCase(Locale.ROOT));
    }

    /** 플레이어가 인증 완료되었는지 확인 */
    public boolean isAuthenticated(Player player) {
        return authSteps.get(player.getUniqueId()) == AuthStep.AUTHENTICATED;
    }

    /** 해당 닉네임이 현재 미인증 상태인지 확인 (명령어 로그 필터용) */
    public boolean isUnauthenticatedName(String name) {
        return name != null && unauthenticatedNames.contains(name.toLowerCase(Locale.ROOT));
    }

    /** 인증 직후 비밀번호 실수 재입력 방지 채팅 쿨다운 중인지 확인 */
    public boolean isInPostAuthChatCooldown(Player player) {
        Long until = recentAuthTime.get(player.getUniqueId());
        if (until == null) return false;
        if (System.currentTimeMillis() < until) return true;
        recentAuthTime.remove(player.getUniqueId(), until);
        return false;
    }

    private static String ipOf(Player player) {
        InetSocketAddress addr = player.getAddress();
        if (addr == null || addr.getAddress() == null) return null;
        return addr.getAddress().getHostAddress();
    }

    /** 인증된 플레이어의 데이터 반환 */
    public PlayerAuthData getAuthData(Player player) {
        return authenticatedPlayers.get(player.getUniqueId());
    }

    /** 현재 인증 단계 반환 */
    public AuthStep getStep(Player player) {
        return authSteps.getOrDefault(player.getUniqueId(), AuthStep.WAITING_ID);
    }
}
