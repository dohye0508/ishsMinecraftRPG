package kr.ishs.raibit.display;

import com.mojang.blaze3d.systems.RenderSystem;
import kr.ishs.raibit.broadcast.GameRendererAccess;
import kr.ishs.raibit.broadcast.LevelRendererAccess;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.util.FogStorage;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

/** 계정 하나로 최대 두 장면을 그린다. 새 장면은 뒤에서 지형을 다 만든 뒤 화면에 올린다. */
public final class Broadcast {
    /** 두 칸을 보여 주는 동안에도 다음 장면을 준비할 지형 하나를 남긴다. */
    private static final int TERRAINS = 3;
    private static final int REHEARSAL = 3;
    private static final int AROUND = 5;
    private static final Style PIXEL = Style.EMPTY
            .withFont(new FontDescription.Resource(Identifier.fromNamespaceAndPath("ishsrpg", "broadcast")))
            .withShadowColor(0);

    /** 반쪽 화면을 그리는 동안의 창 너비. 0이면 실제 창을 따른다. */
    public static int width;
    /** 셰이더 버퍼를 구분하는 칸 이름. */
    public static String pane;
    /** 장면이 바뀐 뒤 처음 그리는 동안만 참이다. */
    public static boolean cut;
    /** 설정이 바뀌어 모든 지형을 다시 만들어야 할 때 올라간다. */
    public static int generation;
    /** 중계에 쓰는 계정이 다른 월드로 건너가는 중이다. */
    public static boolean travelling;
    private static final List<SodiumWorldRenderer> terrains = new ArrayList<>();
    private static List<Pane> panes = List.of();
    private static List<Shot> live = List.of();
    private static List<Shot> next = List.of();
    private static GameRenderer screen;
    private static Camera home;
    private static int rehearsal;
    /** 장면이 바뀐 뒤 아직 그리지 않은 렌더러. */
    private static final Set<GameRenderer> stale = new HashSet<>();
    private static final List<Stop> tour = new ArrayList<>();
    private static Shot scout;
    private static boolean mirroring;

    /** 지형 하나로 미리 둘러볼 자리. */
    private record Stop(SodiumWorldRenderer terrain, Vec3 place, float yaw) {}

    private Broadcast() {}

    public static boolean active() {
        return !terrains.isEmpty();
    }

    public static boolean onAir() {
        return !live.isEmpty();
    }

    public static boolean inPane() {
        return width > 0;
    }

    public static boolean screen(GameRenderer renderer) {
        return renderer == screen;
    }

    /** 주 렌더러가 월드 대신 두 칸을 합쳐야 하는지 확인한다. */
    public static boolean split(GameRenderer renderer) {
        return renderer == screen && live.size() == 2;
    }

    static void receive(Scene scene) {
        if (scene.cameras().length == 0) {
            stop();
            return;
        }
        if (!active()) start();
        for (var terrain : terrains)
            for (Vec3 place : scene.places())
                for (int yaw = 0; yaw < 360; yaw += 90) tour.add(new Stop(terrain, place, yaw));
        List<Shot> plan = new ArrayList<>();
        for (int id : scene.cameras()) plan.add(find(id));
        List<SodiumWorldRenderer> free = new ArrayList<>(terrains);
        for (Shot shot : plan) if (shot != null) free.remove(shot.terrain);
        // 지금 보이는 지형은 남는 것이 없을 때만 넘겨받고, 미리 많이 그려 둔 지형부터 쓴다.
        free.sort(Comparator.comparing(Broadcast::showing).thenComparing(Broadcast::unseen));
        for (int i = 0; i < plan.size(); i++) {
            if (plan.get(i) == null)
                plan.set(i, new Shot(scene.cameras()[i], free.removeFirst(), Minecraft.getInstance().level));
            plan.get(i).caption = scene.captions()[i];
        }
        next = plan.equals(live) ? List.of() : plan;
    }

    private static Shot find(int id) {
        for (Shot shot : live) if (shot.id == id) return shot;
        for (Shot shot : next) if (shot.id == id) return shot;
        return null;
    }

    private static boolean showing(SodiumWorldRenderer terrain) {
        for (Shot shot : live) if (shot.terrain == terrain) return true;
        return false;
    }

    private static long unseen(SodiumWorldRenderer terrain) {
        return tour.stream().filter(stop -> stop.terrain == terrain).count();
    }

    private static void start() {
        Minecraft mc = Minecraft.getInstance();
        screen = mc.gameRenderer;
        home = screen.mainCamera();
        screen.setRenderBlockOutline(false);
        terrains.add(((LevelRendererAccess) mc.levelRenderer).terrain());
        while (terrains.size() < TERRAINS) {
            var terrain = new SodiumWorldRenderer(mc);
            terrain.setLevel(mc.level);
            terrains.add(terrain);
        }
        if (panes.isEmpty()) panes = List.of(new Pane(false), new Pane(true));
        rehearsal = 0;
    }

    public static void travel() {
        travelling = !panes.isEmpty();
    }

    /** 월드를 옮기거나 접속이 끊기면 원래 화면으로 돌아간다. */
    public static void stop() {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        live = next = List.of();
        tour.clear();
        stale.clear();
        scout = null;
        ((GameRendererAccess) screen).mainCamera(home);
        home.setEntity(mc.player);
        screen.setRenderBlockOutline(true);
        var kept = ((LevelRendererAccess) mc.levelRenderer).terrain();
        for (var terrain : terrains) if (terrain != kept) terrain.setLevel(null);
        terrains.clear();
        screen = null;
        home = null;
    }

    public static void tick() {
        // 첫 장면의 카메라는 주 렌더러가 움직인다.
        for (int i = 1; i < live.size(); i++) live.get(i).camera.tick();
        for (Shot shot : next) if (!live.contains(shot)) shot.camera.tick();
        if (onAir()) panes.forEach(Pane::tick);
    }

    /** 새 프레임을 그리기 전에 준비가 끝난 장면으로 바꾼다. */
    public static void frame(DeltaTracker delta) {
        for (Shot shot : live) shot.aim();
        if (next.isEmpty()) {
            if (live.size() == 1) scout(delta);
            return;
        }
        boolean ready = true;
        for (Shot shot : next)
            if (!live.contains(shot)) ready &= shot.warm(delta, ((FogStorage) screen).sodium$getFogParameters());
        if (!ready) return;
        boolean first = live.isEmpty();
        live = next;
        next = List.of();
        stale.add(screen);
        panes.forEach(pane -> stale.add(pane.renderer));
        ((GameRendererAccess) screen).mainCamera(live.getFirst().camera);
        ((LevelRendererAccess) Minecraft.getInstance().levelRenderer).terrain(live.getFirst().terrain);
        for (int i = 0; i < panes.size(); i++) {
            Shot shot = live.get(Math.min(i, live.size() - 1));
            if (first) panes.get(i).open(shot, Minecraft.getInstance().level);
            else panes.get(i).show(shot);
        }
    }

    /** 한 장면만 나가는 동안 쉬는 지형으로 거점을 돌며 미리 그린다. 경기 중 처음 가는 곳에서도 화면이 멈추지 않는다. */
    private static void scout(DeltaTracker delta) {
        if (scout != null && showing(scout.terrain)) scout = null;
        if (scout == null) {
            if (tour.isEmpty()) return;
            var level = Minecraft.getInstance().level;
            for (Stop stop : tour) {
                if (showing(stop.terrain) || !arrived(level, stop.place)) continue;
                tour.remove(stop);
                scout = new Shot(0, stop.terrain, level);
                scout.stand(stop.place, stop.yaw);
                break;
            }
            if (scout == null) return;
        }
        if (scout.build(delta, ((FogStorage) screen).sodium$getFogParameters())) scout = null;
    }

    private static boolean arrived(ClientLevel level, Vec3 place) {
        int x = (int) place.x >> 4, z = (int) place.z >> 4;
        for (int dx = -AROUND; dx <= AROUND; dx += AROUND)
            for (int dz = -AROUND; dz <= AROUND; dz += AROUND)
                if (!level.getChunkSource().hasChunk(x + dx, z + dz)) return false;
        return true;
    }

    public static void panes(DeltaTracker delta) {
        // 경기 중 첫 분할에서 셰이더를 만들며 멈추지 않게 시작할 때 양쪽을 한 번씩 그려 둔다.
        if (live.size() == 2 || onAir() && rehearsal++ < REHEARSAL) panes.forEach(pane -> pane.render(delta));
    }

    public static void draw(GameRenderer renderer, Runnable world) {
        cut = stale.remove(renderer);
        try {
            world.run();
        } finally {
            cut = false;
        }
    }

    public static void compose() {
        var target = screen.mainRenderTarget().getColorTexture();
        int x = 0;
        for (Pane pane : panes) {
            var half = pane.renderer.mainRenderTarget();
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(half.getColorTexture(), target,
                    0, x, 0, 0, 0, half.width, half.height);
            x += half.width;
        }
    }

    /** 블록 변경과 청크 도착은 쉬고 있는 지형에도 전한다. */
    public static void mirror(SodiumWorldRenderer source, Consumer<SodiumWorldRenderer> change) {
        if (mirroring || !terrains.contains(source)) return;
        mirroring = true;
        try {
            for (var terrain : terrains) if (terrain != source) change.accept(terrain);
        } finally {
            mirroring = false;
        }
    }

    public static boolean near(double x, double y, double z, double range) {
        for (Shot shot : live) {
            Vec3 at = shot.camera.position();
            if (at.distanceToSqr(x, y, z) <= range) return true;
        }
        return false;
    }

    public static void eachView(Consumer<Vec3> view) {
        for (Shot shot : live) view.accept(shot.camera.position());
    }

    public static void divider(GuiGraphicsExtractor gui) {
        int middle = gui.guiWidth() / 2;
        if (live.size() == 2) gui.fill(middle - 1, 0, middle + 1, gui.guiHeight(), 0xff091428);
    }

    public static void captions(GuiGraphicsExtractor gui) {
        var font = Minecraft.getInstance().font;
        int w = gui.guiWidth(), h = gui.guiHeight();
        if (live.size() == 1) {
            Component text = text(live.getFirst());
            int width = font.width(text);
            float fit = Math.min(1, (w - 16f) / width);
            gui.pose().pushMatrix();
            gui.pose().translate(w / 2f, h - 72);
            gui.pose().scale(fit);
            gui.textWithBackdrop(font, text, -width / 2, 0, width, -1);
            gui.pose().popMatrix();
            return;
        }
        int widest = live.stream().mapToInt(shot -> font.width(text(shot))).max().orElse(1);
        float scale = Math.min(.85f, (w / 2f - 12) / Math.max(1, widest));
        int y = (int) ((h - 22) / scale) - 23;
        gui.pose().pushMatrix();
        gui.pose().scale(scale);
        for (int i = 0; i < 2; i++) {
            Component text = text(live.get(i));
            boolean packed = packed(live.get(i));
            int x = (int) (w * (.25f + .5f * i) / scale), half = font.width(text) / 2;
            int top = packed ? y + 13 : y + 7;
            gui.fill(x - half, top, x + half, top + 21, 0xff0b1529);
            gui.centeredText(font, text, x, packed ? y : top + 6, -1);
        }
        gui.pose().popMatrix();
    }

    // 픽셀 자막은 LIVE 표식으로 시작한다.
    private static boolean packed(Shot shot) {
        return shot.caption.startsWith("\ue000");
    }

    private static Component text(Shot shot) {
        Component text = Component.literal(shot.caption);
        return packed(shot) ? text.copy().withStyle(PIXEL) : text;
    }
}
