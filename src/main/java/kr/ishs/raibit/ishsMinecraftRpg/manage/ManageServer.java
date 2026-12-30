package kr.ishs.raibit.ishsMinecraftRpg.manage;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import org.bukkit.Bukkit;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.lang.management.ManagementFactory;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Pattern;

/**
 * 관리 포트. 브라우저 화면(manage.html)과 그 화면이 쓰는 /api 를 내준다. config.yml 의 manage 로 켠다.
 * 이 컴퓨터, 사설망, Tailscale 주소에서만 받고, /api 는 모두 비밀번호가 있어야 한다.
 */
final class ManageServer {
    private static final Pattern LITERAL = Pattern.compile("[0-9.]+|[0-9a-fA-F:]+");
    private static final int MAX_FAILURES = 10;
    private static final long FAILURE_WINDOW_MS = 60_000L;
    private static final Gson GSON = new Gson();

    private record Settings(int port, List<String> bind) {}

    private record Failures(int count, long since) {}

    private final IshsMinecraftRpg plugin;
    private final Manage manage;
    private final Path root;
    private final Path tokenFile;
    private final ServerSettings settings;
    private final Map<String, Failures> failures = new HashMap<>();
    private final Map<String, HttpServer> open = new LinkedHashMap<>();

    private ScheduledExecutorService keeper;
    private ExecutorService workers;
    private Settings current;
    private volatile byte[] token = new byte[0];
    private byte[] page;

    ManageServer(IshsMinecraftRpg plugin, Manage manage, Path root, Path tokenFile) {
        this.plugin = plugin;
        this.manage = manage;
        this.root = root;
        this.tokenFile = tokenFile;
        this.settings = new ServerSettings(root);
    }

    /** 바뀐 설정으로 포트를 다시 연다. 이 요청을 받은 포트가 대답을 마칠 수 있도록 닫는 일은 뒤에서 한다 */
    synchronized void configure(ConfigurationSection config) {
        Settings next = null;
        if (config != null && config.getBoolean("enabled")) {
            List<String> bind = new ArrayList<>();
            for (String address : config.getStringList("bind")) {
                if (allowed(address)) bind.add(address.trim());
                else plugin.getLogger().warning("[관리] manage.bind 에는 이 컴퓨터, 사설망, Tailscale 주소만 쓸 수 있습니다: " + address);
            }
            int port = config.getInt("port", 8170);
            if (port < 1 || port > 65535) plugin.getLogger().warning("[관리] manage.port 가 잘못되었습니다: " + port);
            else if (!bind.isEmpty()) next = new Settings(port, bind);
        }
        if (next != null) {
            try {
                token = loadToken(tokenFile).getBytes(StandardCharsets.UTF_8);
            } catch (IOException e) {
                plugin.getLogger().warning("[관리] 비밀번호 파일을 만들지 못해 관리 포트를 열지 않습니다: " + e.getMessage());
                next = null;
            }
        }
        if (java.util.Objects.equals(next, current)) return;
        current = next;
        if (keeper == null) {
            keeper = Executors.newSingleThreadScheduledExecutor(r -> daemon(r, "ishsrpg-manage-keeper"));
            workers = Executors.newFixedThreadPool(4, r -> daemon(r, "ishsrpg-manage"));
            // Tailscale 이 서버보다 늦게 켜지면 그 주소는 아직 없다. 열릴 때까지 다시 해 본다
            keeper.scheduleWithFixedDelay(() -> openMissing(false), 30, 30, TimeUnit.SECONDS);
        }
        keeper.schedule(() -> {
            closeAll(1);
            openMissing(true);
        }, 300, TimeUnit.MILLISECONDS);
    }

    private static Thread daemon(Runnable run, String name) {
        Thread thread = new Thread(run, name);
        thread.setDaemon(true);
        return thread;
    }

    private void openMissing(boolean tell) {
        Settings wanted;
        synchronized (this) {
            wanted = current;
        }
        if (wanted == null) return;
        synchronized (open) {
            for (String address : wanted.bind()) {
                if (open.containsKey(address)) continue;
                try {
                    HttpServer http = HttpServer.create(new InetSocketAddress(InetAddress.getByName(address), wanted.port()), 0);
                    http.createContext("/", this::handle);
                    http.setExecutor(workers);
                    http.start();
                    open.put(address, http);
                    plugin.getLogger().info("[관리] http://" + address + ":" + wanted.port() + " 에서 관리 화면을 엽니다.");
                } catch (IOException e) {
                    if (tell) plugin.getLogger().warning("[관리] " + address + ":" + wanted.port() + " 을(를) 아직 열 수 없습니다 (" + e.getMessage() + "). 30초마다 다시 해 봅니다.");
                }
            }
        }
    }

    private void closeAll(int seconds) {
        synchronized (open) {
            open.values().forEach(http -> http.stop(seconds));
            open.clear();
        }
    }

    synchronized void shutdown() {
        current = null;
        if (keeper == null) return;
        keeper.shutdownNow();
        closeAll(0);
        workers.shutdownNow();
    }

    /** 이 컴퓨터(127), 사설망(10, 172.16, 192.168, fc00::/7), Tailscale(100.64.0.0/10)만. 이름은 어디로 이어질지 몰라 받지 않는다 */
    static boolean allowed(String address) {
        String text = address == null ? "" : address.trim();
        if (!LITERAL.matcher(text).matches()) return false;
        try {
            InetAddress a = InetAddress.getByName(text);
            if (a.isAnyLocalAddress()) return false;
            if (a.isLoopbackAddress() || a.isSiteLocalAddress()) return true;
            byte[] b = a.getAddress();
            return a instanceof Inet4Address ? b[0] == 100 && (b[1] & 0xC0) == 64 : (b[0] & 0xFE) == 0xFC;
        } catch (IOException e) {
            return false;
        }
    }

    static String loadToken(Path file) throws IOException {
        if (Files.isRegularFile(file)) {
            String saved = Files.readString(file, StandardCharsets.UTF_8).trim();
            if (saved.length() >= 32) return saved;
        }
        byte[] random = new byte[32];
        new SecureRandom().nextBytes(random);
        String made = Base64.getUrlEncoder().withoutPadding().encodeToString(random);
        Files.createDirectories(file.getParent());
        Files.writeString(file, made, StandardCharsets.UTF_8);
        return made;
    }

    // ---------------------------------------------------------------- 요청

    private void handle(HttpExchange ex) {
        try (ex) {
            String path = ex.getRequestURI().getPath();
            String method = ex.getRequestMethod();
            if (path.equals("/") && method.equals("GET")) {
                send(ex, 200, "text/html; charset=utf-8", page());
                return;
            }
            if (!path.startsWith("/api/")) {
                fail(ex, 404, "없는 주소입니다.");
                return;
            }
            String from = ex.getRemoteAddress().getAddress().getHostAddress();
            if (locked(from)) {
                fail(ex, 429, "비밀번호를 여러 번 틀렸습니다. 1분 뒤에 다시 해 주세요.");
                return;
            }
            if (!authorized(ex.getRequestHeaders().getFirst("Authorization"))) {
                failed(from);
                fail(ex, 401, "비밀번호가 맞지 않습니다.");
                return;
            }
            try {
                Object answer = answer(method + " " + path.substring(5), ex, from);
                send(ex, 200, "application/json; charset=utf-8", GSON.toJson(answer).getBytes(StandardCharsets.UTF_8));
            } catch (IllegalArgumentException | IllegalStateException | JsonParseException e) {
                fail(ex, 400, String.valueOf(e.getMessage()));
            } catch (TimeoutException e) {
                fail(ex, 504, "서버가 20초 안에 끝내지 못했습니다. 로그를 확인하세요.");
            } catch (IOException e) {
                fail(ex, 502, String.valueOf(e.getMessage()));
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            // 대답을 기다리지 않고 나간 브라우저
        } catch (RuntimeException e) {
            plugin.getLogger().log(java.util.logging.Level.WARNING, "[관리] 요청을 처리하지 못했습니다", e);
        }
    }

    private Object answer(String call, HttpExchange ex, String from) throws IOException, InterruptedException, TimeoutException {
        ConfigFiles files = manage.files();
        switch (call) {
            case "GET status":
                return onServer(this::status);
            case "GET files":
                return Map.of("files", files.list());
            case "GET log":
                return Map.of("lines", tail(root.resolve("logs/latest.log"), 200));
            case "GET server":
                return settings.read();
            default:
        }
        if (!ex.getRequestMethod().equals("POST")) throw new IllegalArgumentException("없는 기능입니다: " + call);
        JsonObject body = body(ex);
        switch (call) {
            case "POST read": {
                String text = files.read(text(body, "file"));
                return Map.of("text", text, "version", version(text));
            }
            case "POST write": {
                String file = text(body, "file");
                String seen = body.has("version") ? body.get("version").getAsString() : null;
                List<String> said = onServer(() -> {
                    // 화면을 열어 둔 사이 다른 사람이 고친 내용을 덮어쓰지 않는다
                    if (files.exists(file) && !version(files.read(file)).equals(seen)) {
                        throw new IllegalArgumentException("그 사이에 파일이 바뀌었습니다. 다시 열어서 고쳐 주세요.");
                    }
                    return manage.change(file, text(body, "text"));
                });
                manage.audit(from, "저장 " + file);
                return Map.of("output", settled(said), "version", version(files.read(file)));
            }
            case "POST value": {
                String file = text(body, "file");
                String key = text(body, "key");
                if (!body.has("value")) return GSON.toJsonTree(new Value(YamlEdit.get(files.read(file), key), null));
                JsonElement value = body.get("value");
                String written = value.isJsonPrimitive() ? value.getAsString() : value.toString();
                List<String> said = onServer(() -> manage.change(file, YamlEdit.set(files.read(file), key, written)));
                manage.audit(from, "변경 " + file + " " + key);
                return GSON.toJsonTree(new Value(YamlEdit.get(files.read(file), key), settled(said)));
            }
            case "POST undo": {
                String file = text(body, "file");
                List<String> said = onServer(() -> manage.undo(file));
                manage.audit(from, "되돌리기 " + file);
                return Map.of("output", settled(said));
            }
            case "POST reload": {
                List<String> said = onServer(() -> manage.reloadPlugin(null));
                manage.audit(from, "설정리로드");
                return Map.of("output", settled(said));
            }
            case "POST command": {
                String command = text(body, "command").strip();
                if (command.startsWith("/")) command = command.substring(1);
                if (command.isEmpty() || command.indexOf('\n') >= 0) throw new IllegalArgumentException("명령어 한 줄을 적어 주세요.");
                String run = command;
                manage.audit(from, "명령어 " + run);
                return Map.of("output", settled(onServer(() -> manage.run(run))));
            }
            case "POST server": {
                String name = text(body, "name");
                JsonElement now = settings.change(name, body.get("value"));
                manage.audit(from, "서버 설정 " + name + " = " + now);
                JsonObject answer = new JsonObject();
                answer.add("value", now);
                return answer;
            }
            default:
                throw new IllegalArgumentException("없는 기능입니다: " + call);
        }
    }

    private record Value(Object value, List<String> output) {}

    /** 서버 스레드에서 실행하고 기다린다 */
    private <T> T onServer(Callable<T> work) throws IOException, InterruptedException, TimeoutException {
        try {
            return Bukkit.getScheduler().callSyncMethod(plugin, work).get(20, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException r) throw r;
            if (e.getCause() instanceof IOException io) throw io;
            throw new IOException(e.getCause());
        }
    }

    /** 다른 플러그인은 명령어의 결과를 조금 뒤에 말하기도 한다. 0.3초 동안 새 말이 없으면 끝난 것으로 본다 */
    private static List<String> settled(List<String> said) throws InterruptedException {
        int seen = -1;
        for (int i = 0; i < 10 && said.size() != seen; i++) {
            seen = said.size();
            Thread.sleep(300);
        }
        return List.copyOf(said);
    }

    private JsonObject status() {
        JsonObject s = new JsonObject();
        JsonArray players = new JsonArray();
        for (Player p : Bukkit.getOnlinePlayers()) {
            JsonObject one = new JsonObject();
            one.addProperty("name", p.getName());
            one.addProperty("client", BedrockSupport.typeOf(p).name());
            one.addProperty("ping", p.getPing());
            one.addProperty("world", p.getWorld().getKey().toString());
            players.add(one);
        }
        s.add("players", players);
        s.addProperty("max", Bukkit.getMaxPlayers());
        s.addProperty("tps", Math.min(20, Bukkit.getTPS()[0]));
        s.addProperty("mspt", Bukkit.getAverageTickTime());
        Runtime memory = Runtime.getRuntime();
        s.addProperty("usedMb", (memory.totalMemory() - memory.freeMemory()) >> 20);
        s.addProperty("maxMb", memory.maxMemory() >> 20);
        s.addProperty("upSeconds", ManagementFactory.getRuntimeMXBean().getUptime() / 1000);
        s.addProperty("version", Bukkit.getVersion());
        s.add("festival", GSON.toJsonTree(manage.run("축제 상태")));
        return s;
    }

    static List<String> tail(Path file, int lines) throws IOException {
        if (!Files.isRegularFile(file)) return List.of();
        try (RandomAccessFile in = new RandomAccessFile(file.toFile(), "r")) {
            long from = Math.max(0, in.length() - 128 * 1024);
            in.seek(from);
            byte[] bytes = new byte[(int) (in.length() - from)];
            in.readFully(bytes);
            List<String> all = new String(bytes, StandardCharsets.UTF_8).lines().toList();
            if (from > 0 && !all.isEmpty()) all = all.subList(1, all.size()); // 가운데부터 읽힌 줄
            return List.copyOf(all.subList(Math.max(0, all.size() - lines), all.size()));
        }
    }

    private static String version(String text) {
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(hash, 0, 12);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonObject body(HttpExchange ex) throws IOException {
        try (InputStream in = ex.getRequestBody()) {
            int limit = ConfigFiles.MAX_BYTES * 2; // JSON 으로 감싸면 글자가 늘어난다
            byte[] bytes = in.readNBytes(limit + 1);
            if (bytes.length > limit) throw new IllegalArgumentException("내용이 너무 깁니다.");
            JsonElement parsed = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8));
            if (!parsed.isJsonObject()) throw new IllegalArgumentException("JSON 으로 보내 주세요.");
            return parsed.getAsJsonObject();
        }
    }

    private static String text(JsonObject body, String name) {
        JsonElement value = body.get(name);
        if (value == null || !value.isJsonPrimitive()) throw new IllegalArgumentException(name + " 이(가) 없습니다.");
        return value.getAsString();
    }

    // ---------------------------------------------------------------- 비밀번호

    private boolean authorized(String header) {
        if (token.length == 0 || header == null || !header.startsWith("Bearer ")) return false;
        return MessageDigest.isEqual(token, header.substring(7).trim().getBytes(StandardCharsets.UTF_8));
    }

    private boolean locked(String from) {
        synchronized (failures) {
            long now = System.currentTimeMillis();
            failures.values().removeIf(f -> now - f.since() > FAILURE_WINDOW_MS);
            Failures f = failures.get(from);
            return f != null && f.count() >= MAX_FAILURES;
        }
    }

    private void failed(String from) {
        int count;
        synchronized (failures) {
            Failures f = failures.merge(from, new Failures(1, System.currentTimeMillis()), (a, b) -> new Failures(a.count() + 1, a.since()));
            count = f.count();
        }
        if (count == MAX_FAILURES) plugin.getLogger().warning("[관리] " + from + " 에서 비밀번호를 " + count + "번 틀려 1분 동안 막습니다.");
    }

    // ---------------------------------------------------------------- 대답

    private synchronized byte[] page() throws IOException {
        if (page == null) {
            try (InputStream in = plugin.getResource("manage.html")) {
                if (in == null) throw new IOException("manage.html 이 jar 안에 없습니다");
                page = in.readAllBytes();
            }
        }
        return page;
    }

    private static void fail(HttpExchange ex, int status, String why) throws IOException {
        send(ex, status, "application/json; charset=utf-8", GSON.toJson(Map.of("error", why)).getBytes(StandardCharsets.UTF_8));
    }

    private static void send(HttpExchange ex, int status, String type, byte[] bytes) throws IOException {
        var headers = ex.getResponseHeaders();
        headers.set("Content-Type", type);
        headers.set("Cache-Control", "no-store");
        headers.set("X-Content-Type-Options", "nosniff");
        headers.set("Referrer-Policy", "no-referrer");
        headers.set("Content-Security-Policy", "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; connect-src 'self'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'");
        ex.sendResponseHeaders(status, bytes.length == 0 ? -1 : bytes.length);
        ex.getResponseBody().write(bytes);
    }
}
