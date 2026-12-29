package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.pack.ItemPackBuilder;
import kr.ishs.raibit.ishsMinecraftRpg.pack.PackServer;
import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import net.kyori.adventure.resource.ResourcePackRequest;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * 화면 왼쪽 위에 고정된 지도. 그림은 {@link ScreenPack} 리소스팩에 들어 있어서 그것을 받은 자바 플레이어에게만 보인다.
 * 받을 수 없는 사람(베드락·교육용, 거절, 내려받는 주소가 밖에서 막혀 있음)은 {@link FloorMap} 이 왼손 지도를 준다.
 */
final class FloorScreen {

    /** CHECKING 내려받을 수 있는 주소를 알아보는 중, LOADING 플레이어가 받는 중 */
    private enum State { CHECKING, LOADING, READY, UNAVAILABLE }

    private static final int MAX_REACHABLE_CACHE = 64;
    private static final long REACHABLE_TTL_MS = 300_000L;

    private record ReachableEntry(CompletableFuture<Boolean> future, long expiresAt) {}

    private static final UUID PACK_ID = UUID.nameUUIDFromBytes("ishsrpg:floor-map".getBytes(StandardCharsets.UTF_8));
    private static final String SERVED_AS = "floor-map";
    private static final Style GLYPHS = Style.style().font(Key.key(ScreenPack.NAMESPACE, ScreenPack.FONT))
            .color(NamedTextColor.WHITE).shadowColor(ShadowColor.none()).build();

    private static final class Shown {
        // 먼저 띄운 보스바가 위 줄이다. 지도를 먼저, 화살표를 다음에 띄워야 화살표가 지도 위에 그려진다
        final BossBar map = bar(), mark = bar();
        String mapText = "", markText = "", targetText = "";

        private static BossBar bar() {
            return BossBar.bossBar(Component.empty(), 0f, BossBar.Color.PINK, BossBar.Overlay.PROGRESS);
        }
    }

    private record MapGlyphKey(String planId, ScreenPack.Size size, int left) {}

    private final JavaPlugin plugin;
    private final PackServer server;
    private final Map<UUID, State> states = new HashMap<>();
    private final Map<UUID, Shown> shown = new HashMap<>();
    private final Map<MapGlyphKey, String> mapGlyphCache = new HashMap<>();
    /** 주소마다 밖에서 닿는지 확인한 결과 (최대 개수와 만료 시간 제한) */
    private final Map<String, ReachableEntry> reachable = new LinkedHashMap<>(MAX_REACHABLE_CACHE, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, ReachableEntry> eldest) {
            return size() > MAX_REACHABLE_CACHE;
        }
    };
    private ScreenPack.Built pack;
    /** 서버가 직접 내려보낼 수도 있는지 (포트를 열었는지) */
    private boolean served;
    /** plans.yml 의 screen.url 에 올려 둔 리소스팩의 SHA-1. 쓸 수 없는 파일이면 null 로 끝난다. 주소를 적지 않았으면 이것 자체가 null */
    private CompletableFuture<byte[]> uploaded;

    FloorScreen(JavaPlugin plugin, PackServer server) {
        this.plugin = plugin;
        this.server = server;
    }

    /** plans.yml 과 config.yml 을 읽은 뒤에 부른다. @return 접속 중인 사람들에게 리소스팩을 다시 보내야 하는지 */
    boolean reload() {
        byte[] before = pack == null ? null : pack.sha1();
        reachable.clear();
        mapGlyphCache.clear();
        pack = null;
        served = false;
        uploaded = null;
        if (FloorPlans.screen() && !FloorPlans.all().isEmpty()) {
            try {
                pack = ScreenPack.build(FloorPlans.all());
                served = server.publish(SERVED_AS, pack.zip(), pack.sha1(), plugin.getConfig().getInt("resource-pack.port", 8163));
                if (!FloorPlans.screenUrl().isEmpty()) uploaded = checkUploaded(FloorPlans.screenUrl(), pack);
            } catch (IllegalArgumentException e) {
                plugin.getLogger().warning("[지도] 화면에 띄우는 지도를 만들지 못했습니다: " + e.getMessage());
            }
        }
        if (pack == null) {
            server.withdraw(SERVED_AS);
            for (Player p : Bukkit.getOnlinePlayers()) hide(p);
            states.clear();
            return false;
        }
        if (Arrays.equals(before, pack.sha1())) {
            states.values().removeIf(s -> s == State.UNAVAILABLE); // 주소를 고쳤을 수 있으니 다시 시도
            return true;
        }
        for (Player p : Bukkit.getOnlinePlayers()) hide(p);
        states.clear();
        return true;
    }

    /** 올려 둔 파일이 지금 지도와 같은지 확인한다. 다르면 다시 올릴 파일을 플러그인 폴더에 만들어 둔다 */
    private CompletableFuture<byte[]> checkUploaded(String url, ScreenPack.Built built) {
        return PackServer.download(url).handle((bytes, error) -> {
            if (error == null && ScreenPack.same(bytes, built.zip())) {
                plugin.getLogger().info("[지도] 화면 지도를 " + url + " 에서 내려받게 합니다.");
                return ItemPackBuilder.digest(bytes);
            }
            Path file = plugin.getDataFolder().toPath().resolve("school-map.zip");
            String remake;
            try {
                Files.write(file, built.zip());
                remake = file + " 을 그 주소에 다시 올리고 /설정리로드 를 하세요.";
            } catch (IOException e) {
                remake = file + " 도 만들지 못했습니다: " + e.getMessage();
            }
            plugin.getLogger().warning("[지도] plans.yml 의 screen.url 을 쓰지 않습니다. "
                    + (error == null ? "올려 둔 파일이 지금 지도와 다릅니다. " : "내려받지 못했습니다(" + error.getMessage() + "). ") + remake);
            return null;
        });
    }

    void shutdown() {
        for (Player p : Bukkit.getOnlinePlayers()) hide(p);
        server.withdraw(SERVED_AS);
    }

    /** 왼손 지도를 주지 않아도 되는 사람인지: 화면에 띄웠거나, 곧 띄울 수 있을 것 같을 때 */
    boolean handles(Player p) {
        State s = states.get(p.getUniqueId());
        return s != null && s != State.UNAVAILABLE;
    }

    boolean ready(Player p) {
        return states.get(p.getUniqueId()) == State.READY;
    }

    // ===== 리소스팩 보내기 =====

    /** 아직 보내지 않았으면 리소스팩을 보낸다 */
    void offer(Player p) {
        if (pack == null || states.containsKey(p.getUniqueId())) return;
        if (BedrockSupport.typeOf(p).isBedrockFamily()) {
            states.put(p.getUniqueId(), State.UNAVAILABLE);
            return;
        }
        if (uploaded == null) {
            offerFromServer(p);
            return;
        }
        states.put(p.getUniqueId(), State.CHECKING);
        CompletableFuture<byte[]> asked = uploaded;
        String url = FloorPlans.screenUrl();
        asked.thenAccept(sha1 -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || asked != uploaded || states.get(p.getUniqueId()) != State.CHECKING) return;
            if (sha1 == null) offerFromServer(p);
            else send(p, url, sha1);
        }));
    }

    /** 서버가 여는 포트에서 직접 내려받게 한다 */
    private void offerFromServer(Player p) {
        String address = served ? server.addressFor(p) : null;
        if (address == null) {
            states.put(p.getUniqueId(), State.UNAVAILABLE);
            return;
        }
        if (server.addressIsConfigured() || PackServer.isLocal(address)) {
            send(p, url(address), pack.sha1());
            return;
        }
        // 터널이나 공유기를 거쳐 들어온 주소: 게임 포트만 열려 있고 리소스팩 포트는 막혀 있을 수 있다.
        // 그대로 보내면 받는 사람이 한참 기다렸다가 실패하므로 서버가 먼저 그 주소로 받아 본다
        states.put(p.getUniqueId(), State.CHECKING);
        checkReachable(address).thenAccept(open -> Bukkit.getScheduler().runTask(plugin, () -> {
            if (!p.isOnline() || states.get(p.getUniqueId()) != State.CHECKING) return;
            if (open) {
                send(p, url(address), pack.sha1());
                return;
            }
            states.put(p.getUniqueId(), State.UNAVAILABLE);
            plugin.getLogger().info("[지도] " + p.getName() + ": " + address + " 로 리소스팩을 받을 수 없어 왼손 지도로 보여 줍니다."
                    + " (화면에 띄우려면 그 포트를 열거나 plans.yml 의 screen.url 을 쓰세요)");
        }));
    }

    private CompletableFuture<Boolean> checkReachable(String address) {
        long now = System.currentTimeMillis();
        ReachableEntry cached = reachable.get(address);
        if (cached != null && cached.expiresAt() > now) return cached.future();
        CompletableFuture<Boolean> future = PackServer.reachablePublic(url(address));
        reachable.put(address, new ReachableEntry(future, now + REACHABLE_TTL_MS));
        return future;
    }

    private String url(String address) {
        return "http://" + address + PackServer.path(pack.sha1());
    }

    private void send(Player p, String url, byte[] sha1) {
        states.put(p.getUniqueId(), State.LOADING);
        p.sendResourcePacks(ResourcePackRequest.resourcePackRequest()
                .packs(ResourcePackInfo.resourcePackInfo(PACK_ID, URI.create(url), HexFormat.of().formatHex(sha1)))
                .prompt(LegacyComponentSerializer.legacySection().deserialize(Messages.get("floor-map.pack-prompt")))
                .required(false).replace(false).build());
    }

    void onStatus(PlayerResourcePackStatusEvent event) {
        if (!PACK_ID.equals(event.getID()) || pack == null) return;
        Player p = event.getPlayer();
        switch (event.getStatus()) {
            case SUCCESSFULLY_LOADED -> states.put(p.getUniqueId(), State.READY);
            case ACCEPTED, DOWNLOADED -> states.put(p.getUniqueId(), State.LOADING);
            default -> {
                hide(p);
                states.put(p.getUniqueId(), State.UNAVAILABLE);
                plugin.getLogger().info("[지도] " + p.getName() + ": 리소스팩 " + event.getStatus() + ", 왼손 지도로 보여 줍니다.");
            }
        }
    }

    void forget(Player p) {
        hide(p);
        states.remove(p.getUniqueId());
    }

    // ===== 화면에 띄우기 =====

    void show(Player p, FloorPlans.Plan plan, ScreenPack.Size size, Location at, QuestDestination target) {
        ScreenPack.Sheet sheet = pack == null ? null : pack.sheets().get(plan.id());
        if (sheet == null) {
            hide(p);
            return;
        }
        int left = FloorPlans.screenLeft();
        int[] xy = ScreenPack.position(plan, sheet, size, at.getX(), at.getZ());
        String map = mapGlyphCache.computeIfAbsent(
                new MapGlyphKey(plan.id(), size, left),
                k -> ScreenPack.map(sheet, size, left));
        String mark = ScreenPack.mark(left, xy[0], xy[1], FloorMapRenderer.direction(plan.turn(at.getYaw())));
        String goal = "";
        if (target != null) {
            int[] pos = ScreenPack.position(plan, sheet, size, target.x(), target.z());
            goal = ScreenPack.mark(left, pos[0], pos[1], target.direction(plan, at));
        }
        Shown s = shown.get(p.getUniqueId());
        boolean fresh = s == null;
        if (fresh) shown.put(p.getUniqueId(), s = new Shown());
        if (!s.mapText.equals(map)) s.map.name(Component.text(s.mapText = map, GLYPHS));
        if (!s.markText.equals(mark) || !s.targetText.equals(goal)) {
            s.markText = mark;
            s.targetText = goal;
            // 두 화살표 모두 글자 폭의 합이 0이므로 같은 줄에 겹쳐도 지도 기준점이 바뀌지 않는다.
            Component markers = Component.text(mark, GLYPHS);
            if (!goal.isEmpty()) markers = markers.append(Component.text(goal, GLYPHS).color(NamedTextColor.AQUA));
            s.mark.name(markers);
        }
        if (fresh) {
            p.showBossBar(s.map);
            p.showBossBar(s.mark);
        }
    }

    void hide(Player p) {
        Shown s = shown.remove(p.getUniqueId());
        if (s == null) return;
        p.hideBossBar(s.map);
        p.hideBossBar(s.mark);
    }
}
