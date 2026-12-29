package kr.ishs.raibit.display;

import kr.ishs.raibit.broadcast.GameRendererAccess;
import kr.ishs.raibit.broadcast.LevelRendererAccess;
import kr.ishs.raibit.broadcast.MinecraftAccess;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.extract.LevelExtractor;

/** 화면 반쪽을 그리는 렌더러. 크기가 바뀌지 않아 경기 중에 버퍼나 셰이더를 다시 만들지 않는다. */
final class Pane {
    private final boolean right;
    final GameRenderer renderer;
    private final LevelRenderer world;
    private final LevelExtractor extractor;

    Pane(boolean right) {
        this.right = right;
        Minecraft mc = Minecraft.getInstance();
        Broadcast.width = width();
        try {
            renderer = new GameRenderer(mc, mc.gameRenderer.itemInHandRenderer, mc.getModelManager());
            world = new LevelRenderer(mc.getEntityRenderDispatcher(), mc.getBlockEntityRenderDispatcher(),
                    mc.getModelManager(), mc.getTextureManager(), mc.getAtlasManager(), mc.getShaderManager(),
                    renderer, Broadcast.width, mc.getWindow().getHeight());
        } finally {
            Broadcast.width = 0;
        }
        extractor = new LevelExtractor(mc, renderer.gameRenderState().levelRenderState, world);
        renderer.setRenderBlockOutline(false);
    }

    private int width() {
        int full = Minecraft.getInstance().getWindow().getWidth();
        return right ? full - full / 2 : full / 2;
    }

    void show(Shot shot) {
        ((GameRendererAccess) renderer).mainCamera(shot.camera);
        ((LevelRendererAccess) world).terrain(shot.terrain);
    }

    void open(Shot shot, ClientLevel level) {
        show(shot);
        inside(() -> {
            extractor.setLevel(level);
            renderer.setLevel(level);
        });
        ((Clouds) world.cloudRenderer()).share(Minecraft.getInstance().levelRenderer.cloudRenderer());
    }

    void tick() {
        ((GameRendererAccess) renderer).lightmapRenderStateExtractor().tick();
    }

    void render(DeltaTracker delta) {
        // 한 지형을 주 화면과 함께 쓰면 주 화면이 프레임 버퍼를 넘긴다.
        boolean shared = ((LevelRendererAccess) world).terrain()
                == ((LevelRendererAccess) Minecraft.getInstance().levelRenderer).terrain();
        inside(() -> {
            try (var gizmos = extractor.collectPerFrameMainThreadGizmos()) {
                renderer.update(delta);
                renderer.extract(delta, true);
            }
            try (var gizmos = world.collectPerFrameRenderThreadGizmos()) {
                renderer.render(delta, true);
            }
            if (shared) world.cloudRenderer().endFrame();
            else world.endFrame();
        });
    }

    /** 게임 코드가 이 칸을 주 화면으로 보게 한다. */
    private void inside(Runnable work) {
        Minecraft mc = Minecraft.getInstance();
        var access = (MinecraftAccess) mc;
        GameRenderer oldRenderer = mc.gameRenderer;
        LevelRenderer oldWorld = mc.levelRenderer;
        LevelExtractor oldExtractor = mc.levelExtractor;
        Broadcast.width = width();
        Broadcast.pane = right ? "right" : "left";
        access.gameRenderer(renderer);
        access.levelRenderer(world);
        access.levelExtractor(extractor);
        try {
            work.run();
        } finally {
            access.gameRenderer(oldRenderer);
            access.levelRenderer(oldWorld);
            access.levelExtractor(oldExtractor);
            Broadcast.width = 0;
        }
    }
}
