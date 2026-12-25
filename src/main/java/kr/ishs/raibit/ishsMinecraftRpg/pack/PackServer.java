package kr.ishs.raibit.ishsMinecraftRpg.pack;

import com.sun.net.httpserver.HttpServer;

import org.bukkit.entity.Player;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * The small web server that hands resource packs to Java players: the item pictures ({@link ItemPacks})
 * and the on-screen map. It runs only while there is a pack to hand out, on {@code resource-pack.port}.
 */
public final class PackServer {
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9._-]+|\\[[0-9a-fA-F:.]+]");
    private static final Pattern WITH_PORT = Pattern.compile("(" + HOST.pattern() + "):\\d{1,5}");
    private static final Pattern LOCAL = Pattern.compile(
            "localhost|127\\..*|10\\..*|192\\.168\\..*|172\\.(1[6-9]|2\\d|3[01])\\..*|\\[?::1]?");

    private record File(String path, byte[] bytes) {}

    private final Logger log;
    private final Map<String, File> files = new ConcurrentHashMap<>();
    private HttpServer http;
    private ExecutorService threads;
    private int port = -1;
    private String address = "";

    public PackServer(Logger log) {
        this.log = log;
    }

    /** {@code address}: config.yml {@code resource-pack.address}, "host" or "host:port", empty for the address the player used. */
    public void configure(String address) {
        this.address = address == null ? "" : address.trim();
    }

    /** Hands out a pack under the given name, replacing that name's previous pack. False when the port can't be opened. */
    public boolean publish(String name, byte[] zip, byte[] sha1, int port) {
        if (!serve(port)) return false;
        files.put(name, new File(path(sha1), zip));
        return true;
    }

    /** Stops handing out a pack, and closes the port when it was the last one. */
    public void withdraw(String name) {
        files.remove(name);
        if (files.isEmpty()) stop();
    }

    public static String path(byte[] sha1) {
        return "/" + HexFormat.of().formatHex(sha1) + ".zip";
    }

    /** "host:port" where this player can download, or null when it is unknown. */
    public String addressFor(Player p) {
        if (!address.isEmpty()) return WITH_PORT.matcher(address).matches() ? address : withPort(address, port);
        InetSocketAddress joined = p.getConnection().getVirtualHost();
        return joined == null ? null : withPort(joined.getHostString(), port);
    }

    /** Whether the admin wrote the address in config.yml, so there is no need to test it. */
    public boolean addressIsConfigured() {
        return !address.isEmpty();
    }

    /** The client decides what the host says, so anything that isn't a plain host name or IP gives null. */
    static String withPort(String host, int port) {
        int nul = host.indexOf('\0'); // modded clients append markers after a NUL
        if (nul >= 0) host = host.substring(0, nul);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        return HOST.matcher(host).matches() ? host + ":" + port : null;
    }

    /** Whether the address belongs to this computer or the local network, which always reaches the port directly. */
    public static boolean isLocal(String hostAndPort) {
        return LOCAL.matcher(hostAndPort.substring(0, hostAndPort.lastIndexOf(':')).toLowerCase(java.util.Locale.ROOT)).matches();
    }

    /** Asks the public address for the pack, the way a player would. Completes on another thread. */
    public static CompletableFuture<Boolean> reachable(String url) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(5))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(false);
        }
        HttpClient client = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(4)).build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .handle((response, error) -> error == null && response.statusCode() == 200);
    }

    /** Downloads a pack an admin put elsewhere, following redirects. Fails unless the answer is 200. */
    public static CompletableFuture<byte[]> download(String url) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build();
        } catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(e);
        }
        HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(Duration.ofSeconds(10)).build();
        return client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenApply(response -> {
            if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
            return response.body();
        });
    }

    private boolean serve(int port) {
        if (http != null && this.port == port) return true;
        stop();
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/", exchange -> {
                try {
                    byte[] body = find(exchange.getRequestURI().getPath());
                    String method = exchange.getRequestMethod();
                    if (body == null || !("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method))) {
                        exchange.sendResponseHeaders(404, -1);
                        return;
                    }
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    boolean head = "HEAD".equalsIgnoreCase(method);
                    exchange.sendResponseHeaders(200, head ? -1 : body.length);
                    if (!head) exchange.getResponseBody().write(body);
                } finally {
                    exchange.close();
                }
            });
            ExecutorService pool = Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "ishsrpg-resource-pack");
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(pool);
            server.start();
            http = server;
            threads = pool;
            this.port = port;
            return true;
        } catch (IOException | RuntimeException e) {
            log.severe("[리소스팩] 포트 " + port + " 에서 리소스팩 서버를 열지 못했습니다: " + e.getMessage()
                    + " (다른 프로그램이 쓰는 포트인지 확인하고 config.yml 의 resource-pack.port 를 바꾸세요)");
            return false;
        }
    }

    private byte[] find(String path) {
        for (File f : files.values()) if (f.path().equals(path)) return f.bytes();
        return null;
    }

    public void stop() {
        if (http != null) http.stop(0);
        if (threads != null) threads.shutdownNow();
        http = null;
        threads = null;
        port = -1;
    }
}
