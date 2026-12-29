package kr.ishs.raibit.feed;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.UUID;

/** 두 관전자에게 같은 장면 번호가 온 동안만 보조 시점을 오른쪽에 표시한다. */
public final class SplitScreen {
    private static final boolean AUX = Boolean.getBoolean("ishsrpg.aux");
    private static FrameBuffer buffer;
    private static DynamicTexture right;
    private static TextureTarget left;
    private static long lastFrame;
    private static long nextCapture;
    private static boolean drawing;
    private static String rightLabel;

    private SplitScreen() {}

    public static void prepare(GuiGraphicsExtractor gui, Component message) {
        drawing = false;
        Minecraft mc = Minecraft.getInstance();
        String tag = message == null ? null : message.getStyle().getInsertion();
        String prefix = AUX ? "ishsrpg:right:" : "ishsrpg:left:";
        if (mc.gui.hud.isHidden() || tag == null || !tag.startsWith(prefix) || mc.player == null || !mc.player.isSpectator()) {
            release();
            return;
        }
        String[] parts = tag.substring(prefix.length()).split(":", 2);
        if (parts.length != (AUX ? 1 : 2)) return;
        try {
            UUID id = UUID.fromString(parts[0]);
            if (buffer != null && !buffer.id.equals(id)) release();
            if (buffer == null) {
                buffer = new FrameBuffer(id, AUX);
                lastFrame = System.currentTimeMillis();
            }
            if (AUX || mc.gui.screen() != null) return;
            buffer.read(SplitScreen::upload);
            if (System.currentTimeMillis() - lastFrame > 400) {
                // 메뉴를 열거나 재접속한 보조 계정은 같은 장면 번호로 파일을 다시 만들 수 있다.
                release();
                return;
            }
            if (right == null) return;
            rightLabel = parts[1];
            RenderTarget target = mc.gameRenderer.mainRenderTarget();
            if (left == null) {
                left = new TextureTarget("Broadcast left", target.width, target.height, false,
                        target.getColorTexture().getFormat());
            } else if (left.width != target.width || left.height != target.height) {
                left.resize(target.width, target.height);
            }
            int w = gui.guiWidth(), h = gui.guiHeight(), half = w / 2;
            var sampler = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR);
            gui.blit(left.getColorTextureView(), sampler, 0, 0, half, h, .25f, .75f, 1, 0);
            float span = Math.min(.5f, .25f * w / h * right.getPixels().getHeight() / right.getPixels().getWidth());
            gui.blit(right.getTextureView(), sampler, half, 0, w, h, .5f - span, .5f + span, 0, 1);
            gui.fill(half - 1, 0, half + 1, h, 0xff091428);
            drawing = true;
        } catch (IOException | IllegalArgumentException ignored) {
            // 보조 계정이 아직 준비되지 않았으면 기본 화면을 그대로 보여 준다.
        }
    }

    private static void upload(ByteBuffer pixels, int w, int h, long time) {
        if (right != null && time == lastFrame) return;
        if (right == null || right.getPixels().getWidth() != w || right.getPixels().getHeight() != h) {
            if (right != null) right.close();
            right = new DynamicTexture("Broadcast right", w, h, false);
        }
        right.getPixels().getPixelBytes().put(pixels);
        right.upload();
        lastFrame = time;
    }

    /** HUD와 채팅을 그리기 전에 월드만 넘긴다. */
    public static void world(RenderTarget target) {
        if (buffer == null) return;
        if (drawing) {
            RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(target.getColorTexture(),
                    left.getColorTexture(), 0, 0, 0, 0, 0, target.width, target.height);
        } else if (AUX && System.nanoTime() >= nextCapture) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !mc.player.isSpectator() || mc.gui.screen() != null || mc.gui.overlay() != null
                    || mc.gui.hud.isHidden() || target.width > 1920 || target.height > 1080) return;
            nextCapture = System.nanoTime() + 29_000_000L;
            FrameBuffer scene = buffer;
            Screenshot.takeScreenshot(target, image -> {
                try (image) {
                    if (buffer == scene) scene.write(image.getPixelBytes(), image.getWidth(), image.getHeight());
                } catch (IOException error) {
                    release();
                }
            });
        }
    }

    public static boolean drawing() {
        return drawing;
    }

    public static boolean labels(GuiGraphicsExtractor gui, Component first) {
        if (!drawing) return false;
        var font = Minecraft.getInstance().font;
        Component second = Component.literal(rightLabel).withStyle(first.getStyle());
        int w = gui.guiWidth(), h = gui.guiHeight();
        float scale = Math.min(.85f, (w / 2f - 12) / Math.max(1, Math.max(font.width(first), font.width(second))));
        gui.pose().pushMatrix();
        gui.pose().scale(scale);
        int y = (int) ((h - 22) / scale) - 23;
        label(gui, first, (int) (w / 4f / scale), y);
        label(gui, second, (int) (w * .75f / scale), y);
        gui.pose().popMatrix();
        return true;
    }

    private static void label(GuiGraphicsExtractor gui, Component text, int x, int y) {
        var font = Minecraft.getInstance().font;
        int width = font.width(text);
        boolean packed = text.getString().startsWith("\ue000");
        int top = packed ? y + 13 : y + 7;
        gui.fill(x - width / 2, top, x + width / 2, top + 21, 0xff0b1529);
        gui.centeredText(font, text, x, packed ? y : top + 6, -1);
    }

    public static void release() {
        drawing = false;
        if (buffer != null) {
            try {
                buffer.close();
            } catch (IOException ignored) {}
            buffer = null;
        }
        if (left != null) left.destroyBuffers();
        if (right != null) right.close();
        left = null;
        right = null;
        lastFrame = 0;
    }
}
