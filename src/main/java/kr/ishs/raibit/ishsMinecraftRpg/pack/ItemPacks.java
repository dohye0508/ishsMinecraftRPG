package kr.ishs.raibit.ishsMinecraftRpg.pack;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;

import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.logging.Logger;
import java.util.regex.Pattern;

/**
 * Item pictures from {@code plugins/ishsMinecraftRpg/textures/<item id>.png}.
 *
 * <p>Java players download the pack from the web server inside this plugin ({@link PackServer}), at the address they
 * used to join and the {@code resource-pack.port} from config.yml. Bedrock and Education players get
 * theirs from Geyser, so this writes the Bedrock pack and mapping into Geyser's folders. Geyser reads
 * them only when it starts, which is why the plugin loads before Geyser.
 */
public final class ItemPacks implements Listener {
    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("ishsrpg:items".getBytes(StandardCharsets.UTF_8));
    private static final String TEXTURES = "textures";
    private static final String SERVED_AS = "items";
    private static final String GEYSER_NAME = "ishsrpg";
    private static final Set<String> FAILURES =
            Set.of("DECLINED", "FAILED_DOWNLOAD", "INVALID_URL", "FAILED_RELOAD", "DISCARDED");
    private static final Pattern GEYSER_CUSTOM_OFF =
            Pattern.compile("(?m)^\\s*(enable-custom-content|add-non-bedrock-items)\\s*:\\s*false\\b");

    private final JavaPlugin plugin;
    private final File jar;
    private final Logger log;
    private final PackServer server;

    private int httpPort = -1;
    private volatile byte[] javaZip;
    private byte[] javaSha1;
    private final Set<UUID> loaded = new HashSet<>();
    private boolean required = true;
    private Component prompt = Component.empty();
    private boolean warnedAddress;
    private String summary = "";

    public ItemPacks(JavaPlugin plugin, File jar, PackServer server) {
        this.server = server;
        this.plugin = plugin;
        this.jar = jar;
        this.log = plugin.getLogger();
    }

    /** Rebuilds the packs. Call after config.yml and items.yml are read. */
    public void reload() {
        FileConfiguration cfg = plugin.getConfig();
        boolean enabled = cfg.getBoolean("resource-pack.enabled", true);
        int port = cfg.getInt("resource-pack.port", 8163);
        server.configure(cfg.getString("resource-pack.address", ""),
                cfg.getStringList("resource-pack.allowed-hosts"));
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
        if (!server.publish(SERVED_AS, packs.javaZip(), packs.javaSha1(), port)) {
            turnOff("아이템 그림을 쓰지 못했습니다. 포트 " + port + " 를 열 수 없습니다. (서버 콘솔 확인)");
            return;
        }

        httpPort = port;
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
        server.withdraw(SERVED_AS);
        loaded.clear();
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
        server.withdraw(SERVED_AS);
    }

    @EventHandler
    public void join(PlayerJoinEvent e) {
        send(e.getPlayer());
    }

    @EventHandler
    public void status(PlayerResourcePackStatusEvent e) {
        if (!PACK_ID.equals(e.getID())) return;
        if (e.getStatus() == PlayerResourcePackStatusEvent.Status.SUCCESSFULLY_LOADED) {
            loaded.add(e.getPlayer().getUniqueId());
            return;
        }
        loaded.remove(e.getPlayer().getUniqueId());
        if (!FAILURES.contains(e.getStatus().name())) return;
        log.warning("[아이템 그림] " + e.getPlayer().getName() + ": 리소스팩 " + e.getStatus().name()
                + (e.getStatus().name().equals("DECLINED")
                        ? " (플레이어가 거절)"
                        : " (포트 " + httpPort + " 가 방화벽에서 열려 있는지, resource-pack.address 가 맞는지 확인)"));
    }

    public boolean loaded(Player p) {
        return javaZip != null && loaded.contains(p.getUniqueId());
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        loaded.remove(e.getPlayer().getUniqueId());
    }

    private void send(Player p) {
        loaded.remove(p.getUniqueId());
        byte[] sha = javaSha1;
        if (javaZip == null || sha == null || isBedrock(p)) return;
        String address = server.addressFor(p);
        if (address == null) {
            if (!warnedAddress)
                log.warning("[아이템 그림] 플레이어가 접속한 주소를 알 수 없습니다. config.yml 의 resource-pack.address 에 서버 주소를 적으세요.");
            warnedAddress = true;
            return;
        }
        // replace(false): leave the on-screen map's pack alone. The same PACK_ID still replaces its own old version.
        p.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create("http://" + address + PackServer.path(sha)), HexFormat.of().formatHex(sha)))
                .prompt(prompt).required(required).replace(false).build());
    }

    /** Bedrock and Education players come through Floodgate and get Geyser's pack instead. */
    private static boolean isBedrock(Player p) {
        return kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport.typeOf(p).isBedrockFamily()
                || p.getUniqueId().getMostSignificantBits() == 0;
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
        File mappings = new File(folder, "custom_mappings/" + GEYSER_NAME + ".json");
        File pack = new File(folder, "packs/" + GEYSER_NAME + ".mcpack");
        File config = new File(folder, "config.yml");
        try {
            if (config.isFile() && GEYSER_CUSTOM_OFF.matcher(Files.readString(config.toPath())).find()) {
                // Without custom items the pack is of no use, and clients would still have to load it.
                boolean removed = Files.deleteIfExists(pack.toPath()) | Files.deleteIfExists(mappings.toPath());
                log.info("[아이템 그림] Geyser config.yml 의 enable-custom-content 가 false 라 베드락·교육용은 원래 마인크래프트 모양으로 보입니다.");
                return removed && geyser.isEnabled();
            }
        } catch (IOException | RuntimeException e) {
            log.warning("[아이템 그림] Geyser 설정을 확인하지 못했습니다: " + e.getMessage());
        }
        boolean changed = write(mappings, packs.geyserMappings());
        changed |= write(pack, packs.bedrockPack());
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

}
