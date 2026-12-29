package kr.ishs.raibit.ishsMinecraftRpg.pack;

import com.sun.net.httpserver.HttpServer;

import org.bukkit.entity.Player;

import java.io.IOException;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * The small web server that hands resource packs to Java players: the item pictures ({@link ItemPacks})
 * and the on-screen map. It runs only while there is a pack to hand out, on {@code resource-pack.port}.
 */
public final class PackServer {
    private static final Pattern HOST = Pattern.compile("[A-Za-z0-9._-]+|\\[[0-9a-fA-F:.]+]");
    private static final Pattern WITH_PORT = Pattern.compile("(" + HOST.pattern() + "):\\d{1,5}");
    private static final Pattern IPV4_LITERAL = Pattern.compile("(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})");
    private static final Pattern IPV6_LITERAL = Pattern.compile("[0-9a-fA-F:.]+");

    private static final int MAX_CONCURRENT = 64;
    private static final int MAX_CONCURRENT_PER_IP = 48;
    private static final int DEFAULT_MAX_REQUESTS_PER_MINUTE = 300;
    private static final int DEFAULT_MAX_NOT_FOUND_PER_HALF_MINUTE = 20;
    private static final long RATE_WINDOW_MS = 60_000L;
    private static final long NOT_FOUND_WINDOW_MS = 30_000L;
    private static final int MAX_TRACKED_IPS = 1024;

    static {
        setDefaultProperty("sun.net.httpserver.maxReqTime", "10");
        setDefaultProperty("sun.net.httpserver.maxRspTime", "30");
        setDefaultProperty("sun.net.httpserver.maxIdleConnections", "32");
        setDefaultProperty("sun.net.httpserver.nodelay", "true");
    }

    private static final HttpClient PROBE_CLIENT = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(Duration.ofSeconds(4))
            .build();

    private static final HttpClient DOWNLOAD_CLIENT = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private record File(String path, byte[] bytes) {}
    private record RateBucket(int count, long windowStartMs) {}

    private final Logger log;
    private final int maxRequestsPerWindow;
    private final int maxNotFoundPerWindow;
    private final Map<String, File> files = new ConcurrentHashMap<>();
    private final AtomicInteger activeRequests = new AtomicInteger();
    private final Map<String, AtomicInteger> activePerIp = new ConcurrentHashMap<>();
    private final Map<String, RateBucket> rateBuckets = new ConcurrentHashMap<>();
    private final Map<String, RateBucket> notFoundBuckets = new ConcurrentHashMap<>();
    private HttpServer http;
    private ExecutorService threads;
    private int port = -1;
    private volatile String address = "";
    private volatile List<String> allowedHosts = List.of();

    public PackServer(Logger log) {
        this(log, DEFAULT_MAX_REQUESTS_PER_MINUTE, DEFAULT_MAX_NOT_FOUND_PER_HALF_MINUTE);
    }

    PackServer(Logger log, int maxRequestsPerWindow, int maxNotFoundPerWindow) {
        this.log = log;
        this.maxRequestsPerWindow = Math.max(1, maxRequestsPerWindow);
        this.maxNotFoundPerWindow = Math.max(1, maxNotFoundPerWindow);
    }

    private static void setDefaultProperty(String key, String value) {
        if (System.getProperty(key) == null) System.setProperty(key, value);
    }

    /** {@code address}: config.yml {@code resource-pack.address}, "host" or "host:port", empty for the address the player used. */
    public void configure(String address) {
        configure(address, List.of());
    }

    /** Configures an explicit pack address and optional virtual-host allowlist for auto-detection. */
    public void configure(String address, List<String> allowedHosts) {
        this.address = address == null ? "" : address.trim();
        List<String> normalized = new ArrayList<>();
        if (allowedHosts != null) {
            for (String entry : allowedHosts) {
                if (entry == null) continue;
                String trimmed = entry.trim().toLowerCase(Locale.ROOT);
                while (trimmed.endsWith(".")) trimmed = trimmed.substring(0, trimmed.length() - 1);
                if (!trimmed.isEmpty()) normalized.add(trimmed);
            }
        }
        this.allowedHosts = List.copyOf(normalized);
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

    /** "host:port" where this player can download, or null when it is unknown or disallowed. */
    public String addressFor(Player p) {
        if (!address.isEmpty()) return WITH_PORT.matcher(address).matches() ? address : withPort(address, port);
        InetSocketAddress joined = p.getConnection().getVirtualHost();
        if (joined == null) return null;
        String candidate = withPort(joined.getHostString(), port);
        return candidate != null && isAllowedVirtualHost(candidate) ? candidate : null;
    }

    /** Whether the admin wrote the address in config.yml, so there is no need to test it. */
    public boolean addressIsConfigured() {
        return !address.isEmpty();
    }

    /** Whether the virtual host may be used when {@code resource-pack.address} is empty. */
    public boolean isAllowedVirtualHost(String hostAndPort) {
        if (hostAndPort == null || hostAndPort.isEmpty()) return false;
        if (addressIsConfigured() || isLocal(hostAndPort)) return true;
        String host = extractHost(hostAndPort);
        if (host == null || host.isEmpty()) return false;
        for (String rule : allowedHosts) {
            if (rule.equals(host)) return true;
            if (rule.startsWith("*.")) {
                String suffix = rule.substring(1); // keeps leading dot
                if (host.length() > suffix.length() && host.endsWith(suffix)) return true;
            } else if (rule.startsWith(".") && host.length() > rule.length() && host.endsWith(rule)) {
                return true;
            }
        }
        return false;
    }

    /** The client decides what the host says, so anything that isn't a plain host name or IP gives null. */
    static String withPort(String host, int port) {
        int nul = host.indexOf('\0'); // modded clients append markers after a NUL
        if (nul >= 0) host = host.substring(0, nul);
        if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        return HOST.matcher(host).matches() ? host + ":" + port : null;
    }

    /** Extracts the lowercase host name or unbracketed IP literal from "host:port". */
    private static String extractHost(String hostAndPort) {
        if (hostAndPort == null) return null;
        int colon = hostAndPort.lastIndexOf(':');
        if (colon <= 0) return null;
        String host = hostAndPort.substring(0, colon).trim().toLowerCase(Locale.ROOT);
        if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
        while (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        return host;
    }

    /**
     * Whether the address belongs to this computer, local network, or other restricted non-public IP range.
     * Never performs external DNS lookups; use {@link #reachablePublic(String)} for remote host probes.
     */
    public static boolean isLocal(String hostAndPort) {
        String host = extractHost(hostAndPort);
        if (host == null || host.isEmpty()) return false;
        if (host.equals("localhost") || host.endsWith(".localhost") || host.endsWith(".local")) return true;
        InetAddress literal = parseIpLiteral(host);
        return literal != null && isRestrictedAddress(literal);
    }

    /** Parses an IPv4 or IPv6 literal without triggering DNS resolution, or returns null. */
    private static InetAddress parseIpLiteral(String host) {
        var v4 = IPV4_LITERAL.matcher(host);
        if (v4.matches()) {
            byte[] octets = new byte[4];
            for (int i = 0; i < 4; i++) {
                int part = Integer.parseInt(v4.group(i + 1));
                if (part < 0 || part > 255) return null;
                octets[i] = (byte) part;
            }
            try { return InetAddress.getByAddress(octets); } catch (IOException e) { return null; }
        }
        if (host.indexOf(':') >= 0 && IPV6_LITERAL.matcher(host).matches()) {
            try { return InetAddress.getByName(host); } catch (IOException e) { return null; }
        }
        return null;
    }

    static boolean isRestrictedAddress(InetAddress addr) {
        if (addr == null) return true;
        if (addr.isAnyLocalAddress()
                || addr.isLoopbackAddress()
                || addr.isLinkLocalAddress()
                || addr.isSiteLocalAddress()
                || addr.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = addr.getAddress();
        if (addr instanceof Inet6Address && bytes.length == 16) {
            // IPv6 Unique Local Address (fc00::/7)
            return (bytes[0] & 0xfe) == 0xfc;
        }
        if (addr instanceof Inet4Address && bytes.length == 4) {
            int b0 = bytes[0] & 0xff;
            int b1 = bytes[1] & 0xff;
            // 0.0.0.0/8 ("this host") and 100.64.0.0/10 (Carrier-Grade NAT)
            return b0 == 0 || (b0 == 100 && b1 >= 64 && b1 <= 127);
        }
        return false;
    }

    /** Asks the address for the pack with a HEAD request, reusing a shared HttpClient without following redirects. */
    public static CompletableFuture<Boolean> reachable(String url) {
        HttpRequest request;
        try {
            URI uri = URI.create(url);
            if (!isHttpUri(uri)) return CompletableFuture.completedFuture(false);
            request = HttpRequest.newBuilder(uri).timeout(Duration.ofSeconds(5))
                    .method("HEAD", HttpRequest.BodyPublishers.noBody()).build();
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(false);
        }
        return PROBE_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.discarding())
                .handle((response, error) -> error == null && response.statusCode() == 200);
    }

    /**
     * Checks that a URL resolves solely to public IP addresses before sending a HEAD probe.
     * Prevents SSRF against loopback, private, link-local, metadata, or CGNAT endpoints.
     */
    public static CompletableFuture<Boolean> reachablePublic(String url) {
        URI uri;
        try {
            uri = URI.create(url);
        } catch (IllegalArgumentException e) {
            return CompletableFuture.completedFuture(false);
        }
        if (!isHttpUri(uri)) return CompletableFuture.completedFuture(false);
        String host = uri.getHost();
        if (isLocal(host + ":80")) return CompletableFuture.completedFuture(false);
        return CompletableFuture.supplyAsync(() -> {
            try {
                InetAddress[] resolved = InetAddress.getAllByName(host);
                if (resolved.length == 0) return false;
                for (InetAddress addr : resolved) {
                    if (isRestrictedAddress(addr)) return false;
                }
                return true;
            } catch (Exception e) {
                return false;
            }
        }).thenCompose(allowed -> allowed ? reachable(url) : CompletableFuture.completedFuture(false));
    }

    private static boolean isHttpUri(URI uri) {
        if (uri == null || uri.getHost() == null || uri.getScheme() == null) return false;
        String scheme = uri.getScheme().toLowerCase(Locale.ROOT);
        return scheme.equals("http") || scheme.equals("https");
    }

    /** Downloads a pack an admin put elsewhere, following redirects. Fails unless the answer is 200. */
    public static CompletableFuture<byte[]> download(String url) {
        HttpRequest request;
        try {
            request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(30)).build();
        } catch (IllegalArgumentException e) {
            return CompletableFuture.failedFuture(e);
        }
        return DOWNLOAD_CLIENT.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray()).thenApply(response -> {
            if (response.statusCode() != 200) throw new IllegalStateException("HTTP " + response.statusCode());
            return response.body();
        });
    }

    private boolean serve(int port) {
        if (http != null && this.port == port) return true;
        stop();
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 64);
            server.createContext("/", exchange -> {
                String remoteIp = remoteIp(exchange.getRemoteAddress());
                AtomicInteger ipActive = null;
                boolean countedGlobal = false;
                boolean countedIp = false;
                try {
                    exchange.getResponseHeaders().set("Connection", "close");
                    if (activeRequests.incrementAndGet() > MAX_CONCURRENT) {
                        countedGlobal = true;
                        exchange.sendResponseHeaders(503, -1);
                        return;
                    }
                    countedGlobal = true;
                    ipActive = activePerIp.computeIfAbsent(remoteIp, k -> new AtomicInteger());
                    if (ipActive.incrementAndGet() > MAX_CONCURRENT_PER_IP) {
                        countedIp = true;
                        exchange.sendResponseHeaders(429, -1);
                        return;
                    }
                    countedIp = true;
                    long now = System.currentTimeMillis();
                    if (!allowRate(rateBuckets, remoteIp, maxRequestsPerWindow, RATE_WINDOW_MS, now)) {
                        exchange.sendResponseHeaders(429, -1);
                        return;
                    }
                    byte[] body = find(exchange.getRequestURI().getPath());
                    String method = exchange.getRequestMethod();
                    if (body == null || !("GET".equalsIgnoreCase(method) || "HEAD".equalsIgnoreCase(method))) {
                        if (!allowRate(notFoundBuckets, remoteIp, maxNotFoundPerWindow, NOT_FOUND_WINDOW_MS, now)) {
                            exchange.sendResponseHeaders(429, -1);
                            return;
                        }
                        exchange.sendResponseHeaders(404, -1);
                        return;
                    }
                    exchange.getResponseHeaders().set("Content-Type", "application/zip");
                    exchange.getResponseHeaders().set("Cache-Control", "public, max-age=31536000, immutable");
                    boolean head = "HEAD".equalsIgnoreCase(method);
                    exchange.sendResponseHeaders(200, head ? -1 : body.length);
                    if (!head) exchange.getResponseBody().write(body);
                } finally {
                    if (countedIp && ipActive != null && ipActive.decrementAndGet() <= 0) {
                        activePerIp.remove(remoteIp, ipActive);
                    }
                    if (countedGlobal) activeRequests.decrementAndGet();
                    exchange.close();
                }
            });
            ExecutorService pool = new ThreadPoolExecutor(
                    4, 32, 30L, TimeUnit.SECONDS,
                    new ArrayBlockingQueue<>(256),
                    r -> {
                        Thread t = new Thread(r, "ishsrpg-resource-pack");
                        t.setDaemon(true);
                        return t;
                    },
                    new ThreadPoolExecutor.DiscardPolicy());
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

    private static String remoteIp(InetSocketAddress remote) {
        if (remote == null || remote.getAddress() == null) return "unknown";
        return remote.getAddress().getHostAddress();
    }

    private static boolean allowRate(Map<String, RateBucket> buckets, String ip, int maxCount, long windowMs, long now) {
        if (buckets.size() > MAX_TRACKED_IPS) {
            buckets.entrySet().removeIf(e -> now - e.getValue().windowStartMs() >= windowMs);
            if (buckets.size() > MAX_TRACKED_IPS) {
                var it = buckets.entrySet().iterator();
                int drop = buckets.size() - MAX_TRACKED_IPS;
                while (drop > 0 && it.hasNext()) {
                    it.next();
                    it.remove();
                    drop--;
                }
            }
        }
        RateBucket bucket = buckets.compute(ip, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs() >= windowMs) {
                return new RateBucket(1, now);
            }
            return new RateBucket(existing.count() + 1, existing.windowStartMs());
        });
        return bucket.count() <= maxCount;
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
        activeRequests.set(0);
        activePerIp.clear();
        rateBuckets.clear();
        notFoundBuckets.clear();
    }
}
