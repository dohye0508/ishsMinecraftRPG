package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapCursor;
import org.bukkit.map.MapCursorCollection;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/**
 * 지도 한 장(플레이어 한 명)을 그린다. 서버가 1초에 몇 번씩 부르므로, 보이는 부분이 그대로면 다시 그리지 않고
 * 내 위치 화살표만 옮긴다. 다른 플레이어는 그리지 않는다.
 */
final class FloorMapRenderer extends MapRenderer {

    private final SchoolQuests quests;
    private MapCanvas lastCanvas;
    private FloorPlans.Plan plan;
    private FloorPlans.Frame frame;
    private final byte[] pixels = new byte[FloorPlans.SIZE * FloorPlans.SIZE];

    FloorMapRenderer(SchoolQuests quests) {
        super(true);
        this.quests = quests;
    }

    @Override
    @SuppressWarnings("deprecation") // 색 번호로 바로 그려야 빠르다
    public void render(MapView view, MapCanvas canvas, Player player) {
        Location at = player.getLocation();
        FloorPlans.Plan now = FloorPlans.at(at);
        if (now == null) return; // 곧 FloorMap 이 지도를 거둔다
        FloorPlans.Frame next = FloorPlans.frame(now, player.isSneaking(), at.getX(), at.getZ());
        if (canvas != lastCanvas || now != plan || frame == null || next.picture() != frame.picture() || next.left() != frame.left() || next.top() != frame.top()) {
            FloorPlans.draw(now, next, pixels);
            for (int i = 0; i < pixels.length; i++) canvas.setPixel(i % FloorPlans.SIZE, i / FloorPlans.SIZE, pixels[i]);
        }
        lastCanvas = canvas;
        plan = now;
        frame = next;

        MapCursorCollection cursors = new MapCursorCollection();
        QuestDestination target = quests.destination(player);
        if (target != null) {
            double x = next.markX(now, target.x()), y = next.markY(now, target.z());
            boolean clipped = x < 0 || x >= FloorPlans.SIZE || y < FloorPlans.TITLE || y >= FloorPlans.SIZE;
            cursors.addCursor(new MapCursor(coordinate(x), coordinate(Math.max(FloorPlans.TITLE, y)),
                    clipped ? target.bearing(now, at) : target.direction(now, at),
                    MapCursor.Type.BLUE_MARKER, true, Component.text(target.label())));
        }
        cursors.addCursor(new MapCursor(coordinate(next.markX(now, at.getX())), coordinate(next.markY(now, at.getZ())),
                direction(now.turn(at.getYaw())),
                MapCursor.Type.RED_MARKER, true));
        canvas.setCursors(cursors);
    }

    /** 지도 픽셀(0..128) → 화살표 좌표(-128..127) */
    static byte coordinate(double pixel) {
        return (byte) Math.max(-128, Math.min(127, Math.round(pixel * 2 - FloorPlans.SIZE)));
    }

    /** 바라보는 방향 → 화살표 방향 16단계 (0 = 남쪽) */
    static byte direction(float yaw) {
        return (byte) (Math.round(yaw * 16 / 360) & 15);
    }
}
