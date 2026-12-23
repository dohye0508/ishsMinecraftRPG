package kr.ishs.raibit.ishsMinecraftRpg.pack;

import com.sun.net.httpserver.HttpServer;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Item pictures from {@code plugins/ishsMinecraftRpg/textures/<item id>.png}.
 *
 * <p>Java players download the pack from a small web server inside this plugin, at the address they
 * used to join and the {@code resource-pack.port} from config.yml. Bedrock and Education players get
 * theirs from Geyser, so this writes the Bedrock pack and mapping into Geyser's folders. Geyser reads
 * them only when it starts, which is why the plugin loads before Geyser.
 */
public final class ItemPacks implements Listener {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("ishsrpg:items".getBytes(StandardCharsets.UTF_8));
    private static final String TEXTURES = "textures";
    private static final String GEYSER_NAME = "ishsrpg";
    private static final Set<String> FAILURES =
            Set.of("DECLINED", "FAILED_DOWNLOAD", "INVALID_URL", "FAILED_RELOAD", "DISCARDED");
    private static final Pattern GEYSER_CUSTOM_OFF =
            Pattern.compile("(?m)^\\s*(enable-custom-content|add-non-bedrock-items)\\s*:\\s*false\\b");

    private final JavaPlugin plugin;
    private final File jar;
    private final Logger log;

    private HttpServer http;
    private ExecutorService httpThreads;
    private int httpPort = -1;
    private volatile byte[] javaZip;
    private byte[] javaSha1;
    private String address = "";
    private boolean required = true;
    private Component prompt = Component.empty();
    private boolean warnedAddress;
    private String summary = "";

    public ItemPacks(JavaPlugin plugin, File jar) {
        this.plugin = plugin;
        this.jar = jar;
        this.log = plugin.getLogger();
    }

    /** Rebuilds the packs. Call after config.yml and items.yml are read. */
    public void reload() {
        FileConfiguration cfg = plugin.getConfig();
        boolean enabled = cfg.getBoolean("resource-pack.enabled", true);
        int port = cfg.getInt("resource-pack.port", 8163);
        address = cfg.getString("resource-pack.address", "").trim();
        required = cfg.getBoolean("resource-pack.required", true);
        prompt = LegacyComponentSerializer.legacyAmpersand().deserialize(cfg.getString("resource-pack.prompt", ""));
        warnedAddress = false;

        byte[] previous = javaSha1;
        if (!enabled) {
            turnOff("아이템 그림을 껐습니다. (config.yml resource-pack.enabled)");
            return;
        }
        File dir = new File(plugin.getDataFolder(), TEXTURES);
        if (!dir.exists()) extractDefaults();
        ItemPackBuilder.Packs packs = ItemPackBuilder.build(readTextures(dir));
        if (packs.isEmpty()) {
            turnOff("아이템 그림이 없습니다. (plugins/ishsMinecraftRpg/textures 폴더가 비어 있음)");
            return;
        }
        if (port < 1 || port > 65535) {
            log.warning("[아이템 그림] config.yml 의 resource-pack.port 값이 잘못되었습니다: " + port);
            turnOff("아이템 그림을 쓰지 못했습니다. config.yml 의 resource-pack.port 를 확인하세요.");
            return;
        }
        if (!serve(port)) {
            turnOff("아이템 그림을 쓰지 못했습니다. 포트 " + port + " 를 열 수 없습니다. (서버 콘솔 확인)");
            return;
        }

        boolean bedrockChanged = writeGeyser(packs);
        javaZip = packs.javaZip();
        javaSha1 = packs.javaSha1();
        CustomItems.setTextured(packs.ids());
        if (!Arrays.equals(previous, javaSha1)) for (Player p : Bukkit.getOnlinePlayers()) send(p);
        summary = "아이템 그림 " + packs.ids().size() + "종을 적용했습니다. (자바: 포트 " + port + ")"
                + (bedrockChanged ? " 베드락은 서버를 다시 켜야 바뀝니다." : "");
        log.info("[아이템 그림] " + packs.ids().size() + "종, 포트 " + port + " 에서 자바 리소스팩을 내보냅니다.");
    }

    /** Items keep the plain Minecraft look: an item model without a pack would show a missing texture. */
    private void turnOff(String reason) {
        stop();
        javaZip = null;
        javaSha1 = null;
        CustomItems.setTextured(Set.of());
        summary = reason;
    }

    /** One line for /설정리로드. */
    public String summary() {
        return summary;
    }

    public void shutdown() {
        stop();
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        send(e.getPlayer());
    }

    @EventHandler
    public void status(PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID()) || !FAILURES.contains(e.getStatus().name())) return;
        log.warning("[아이템 그림] " + e.getPlayer().getName() + ": 리소스팩 " + e.getStatus().name()
                + (e.getStatus().name().equals("DECLINED")
                        ? " (플레이어가 거절)"
                        : " (포트 " + httpPort + " 가 방화벽에서 열려 있는지, resource-pack.address 가 맞는지 확인)"));
    }

    private void send(Player p) {
        byte[] sha = javaSha1;
        if (javaZip == null || sha == null || isBedrock(p)) return;
        String host = address;
        if (host.isEmpty()) {
            InetSocketAddress joined = p.getConnection().getVirtualHost();
            host = joined == null ? "" : joined.getHostString();
            int nul = host.indexOf('\0'); // modded clients append markers after a NUL
            if (nul >= 0) host = host.substring(0, nul);
            if (host.endsWith(".")) host = host.substring(0, host.length() - 1);
        }
        if (host.isEmpty()) {
            if (!warnedAddress)
                log.warning("[아이템 그림] 플레이어가 접속한 주소를 알 수 없습니다. config.yml 의 resource-pack.address 에 서버 주소를 적으세요.");
            warnedAddress = true;
            return;
        }
        if (host.indexOf(':') >= 0 && !host.startsWith("[")) host = "[" + host + "]";
        String url = "http://" + host + ":" + httpPort + "/" + HexFormat.of().formatHex(sha) + ".zip";
        p.setResourcePack(PACK_ID, url, sha, prompt, required);
    }

    /** Bedrock and Education players come through Floodgate and get Geyser's pack instead. */
    private static boolean isBedrock(Player p) {
        Plugin floodgate = find("floodgate");
        if (floodgate == null) return false;
        try {
            Class<?> api = Class.forName(
                    "org.geysermc.floodgate.api.FloodgateApi", true, floodgate.getClass().getClassLoader());
            Object instance = api.getMethod("getInstance").invoke(null);
            return Boolean.TRUE.equals(api.getMethod("isFloodgatePlayer", UUID.class).invoke(instance, p.getUniqueId()));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
            // Floodgate gives unlinked Bedrock players UUIDs that start with 64 zero bits.
            return p.getUniqueId().getMostSignificantBits() == 0;
        }
    }

    private static Plugin find(String name) {
        for (Plugin p : Bukkit.getPluginManager().getPlugins()) {
            String n = p.getName().toLowerCase(Locale.ROOT);
            if (name.equals("geyser") ? n.contains("geyser") && !n.contains("floodgate") : n.contains(name)) return p;
        }
        return null;
    }

    private List<ItemPackBuilder.Texture> readTextures(File dir) {
        Map<String, CustomItems.Appearance> items = new HashMap<>();
        for (CustomItems.Appearance a : CustomItems.appearances()) items.put(a.id(), a);
        File[] files = dir.listFiles((d, n) -> n.toLowerCase(Locale.ROOT).endsWith(".png"));
        if (files == null) return List.of();
        Arrays.sort(files);
        List<ItemPackBuilder.Texture> textures = new ArrayList<>();
        for (File f : files) {
            String id = f.getName().substring(0, f.getName().length() - 4);
            CustomItems.Appearance item = items.get(id);
            if (item == null || !ItemPackBuilder.validId(id)) {
                log.warning("[아이템 그림] textures/" + f.getName()
                        + ": items.yml 에 같은 ID의 아이템이 없어 건너뜁니다. (파일 이름은 아이템 ID와 같은 영어 소문자여야 합니다)");
                continue;
            }
            try {
                byte[] png = Files.readAllBytes(f.toPath());
                String problem = ItemPackBuilder.problem(png);
                if (problem != null) {
                    log.warning("[아이템 그림] textures/" + f.getName() + ": " + problem + ". 건너뜁니다.");
                    continue;
                }
                textures.add(new ItemPackBuilder.Texture(id, item.material(), item.name(), item.handheld(), png));
            } catch (IOException e) {
                log.warning("[아이템 그림] textures/" + f.getName() + " 을 읽지 못했습니다: " + e.getMessage());
            }
        }
        return textures;
    }

    /** First run: copy the pictures bundled in the jar. Afterwards the server folder decides. */
    private void extractDefaults() {
        if (jar == null || !jar.isFile()) return;
        try (JarFile file = new JarFile(jar)) {
            for (JarEntry entry : Collections.list(file.entries())) {
                String name = entry.getName();
                if (!entry.isDirectory() && name.startsWith(TEXTURES + "/") && name.endsWith(".png")
                        && !new File(plugin.getDataFolder(), name).exists())
                    plugin.saveResource(name, false);
            }
        } catch (IOException e) {
            log.warning("[아이템 그림] 기본 그림을 꺼내지 못했습니다: " + e.getMessage());
        }
    }

    /** @return whether a Bedrock file changed while Geyser was already running */
    private boolean writeGeyser(ItemPackBuilder.Packs packs) {
        Plugin geyser = find("geyser");
        if (geyser == null) return false;
        File folder = geyser.getDataFolder();
        boolean changed = write(new File(folder, "custom_mappings/" + GEYSER_NAME + ".json"), packs.geyserMappings());
        changed |= write(new File(folder, "packs/" + GEYSER_NAME + ".mcpack"), packs.bedrockPack());
        File config = new File(folder, "config.yml");
        try {
            if (config.isFile() && GEYSER_CUSTOM_OFF.matcher(Files.readString(config.toPath())).find())
                log.warning("[아이템 그림] Geyser config.yml 의 enable-custom-content 를 true 로 바꿔야 베드락·교육용에서 아이템 그림이 보입니다.");
        } catch (IOException | RuntimeException ignored) {
            // Only a hint; a Geyser config we can't read doesn't stop the Java pack.
        }
        if (changed && geyser.isEnabled())
            log.warning("[아이템 그림] 베드락용 그림을 바꿨습니다. 서버를 다시 켜야 베드락·교육용 플레이어에게 보입니다.");
        return changed && geyser.isEnabled();
    }

    private boolean write(File target, byte[] bytes) {
        try {
            if (target.isFile() && Arrays.equals(Files.readAllBytes(target.toPath()), bytes)) return false;
            Files.createDirectories(target.getParentFile().toPath());
            Files.write(target.toPath(), bytes);
            return true;
        } catch (IOException e) {
            log.warning("[아이템 그림] " + target + " 을 쓰지 못했습니다: " + e.getMessage());
            return false;
        }
    }

    private boolean serve(int port) {
        if (http != null && httpPort == port) return true;
        stop();
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress(port), 0);
            server.createContext("/", exchange -> {
                try {
                    byte[] body = javaZip;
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
            ExecutorService threads = Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "ishsrpg-item-pack");
                t.setDaemon(true);
                return t;
            });
            server.setExecutor(threads);
            server.start();
            http = server;
            httpThreads = threads;
            httpPort = port;
            return true;
        } catch (IOException | RuntimeException e) {
            log.severe("[아이템 그림] 포트 " + port + " 에서 리소스팩 서버를 열지 못했습니다: " + e.getMessage()
                    + " (다른 프로그램이 쓰는 포트인지 확인하고 config.yml 의 resource-pack.port 를 바꾸세요)");
            return false;
        }
    }

    private void stop() {
        if (http != null) http.stop(0);
        if (httpThreads != null) httpThreads.shutdownNow();
        http = null;
        httpThreads = null;
        httpPort = -1;
    }
}
