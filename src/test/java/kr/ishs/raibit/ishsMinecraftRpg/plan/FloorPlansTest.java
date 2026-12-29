package kr.ishs.raibit.ishsMinecraftRpg.plan;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import kr.ishs.raibit.ishsMinecraftRpg.zone.Zones;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** plans.yml 과 plans/*.png: 어디에서 어느 지도가 뜨고, 내 위치가 맞는 자리에 찍히는지 */
class FloorPlansTest {

    private static final List<String> warnings = new ArrayList<>();

    @BeforeAll
    static void load() {
        Logger log = Logger.getAnonymousLogger();
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { warnings.add(r.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        Zones.load(TestSupport.plugin("zones.yml"), log);
        FloorPlans.load(TestSupport.plugin("plans.yml"), path -> {
            Path file = Path.of("configs", "ishsMinecraftRpg").resolve(path);
            return Files.exists(file) ? Files.newInputStream(file) : null;
        }, log);
    }

    private static String at(double x, double y, double z) {
        FloorPlans.Plan plan = FloorPlans.at(x, y, z);
        return plan == null ? null : plan.id();
    }

    @Test
    void everyPlanIsReadable() {
        assertEquals(List.of(), warnings);
        assertEquals(TestSupport.plugin("plans.yml").getConfigurationSection("plans").getKeys(false).size(), FloorPlans.all().size());
    }

    @Test
    void eachFloorHasItsOwnPlan() {
        // 본관 북쪽 복도에서 1층부터 4층까지
        assertEquals("main_1", at(300.5, -34, 116.5));
        assertEquals("main_2", at(300.5, -29, 116.5));
        assertEquals("main_3", at(300.5, -24, 116.5));
        assertEquals("main_4", at(280.5, -18, 112.5));
        assertEquals("new_1", at(180.5, -45, 95.5));
        assertEquals("new_3", at(180.5, -34, 94.5));
        assertEquals("lab_1", at(260.5, -29, 72.5));
        assertEquals("cafeteria", at(395.5, -25, 110.5));
    }

    @Test
    void outdoorsShowsTheCampusAndOutsideShowsNothing() {
        assertEquals("campus", at(305.5, -34, 156.5), "스폰");
        assertEquals("campus", at(168.5, -45, 148.5), "운동장");
        assertEquals("campus", at(320.5, -28, 90.5), "실험동 쪽 다리");
        assertEquals("campus", at(300.5, -10, 125.5), "본관 옥상");
        assertNull(at(231.5, -43, 363.5), "인증 대기소");
        assertNull(at(485, -20, 120), "다른 건물");
        assertNull(at(20, -45, 100), "학교 밖");
    }

    /** 가까이 보든 전체를 보든, 화살표 아래의 색이 원래 그림에서 내 자리의 색과 같아야 한다 */
    @Test
    void theMarkIsWhereThePlayerStands() {
        byte[] out = new byte[FloorPlans.SIZE * FloorPlans.SIZE];
        for (FloorPlans.Plan p : FloorPlans.all()) {
            for (int bz = 0; bz < p.blocksDeep(); bz++) {
                for (int bx = 0; bx < p.blocksWide(); bx++) {
                    double x = p.x() + bx + 0.5, z = p.z() + bz + 0.5;
                    if (!p.covers(x, z) || (bx + bz) % 7 != 0) continue;
                    for (boolean whole : new boolean[]{false, true}) {
                        FloorPlans.Frame f = FloorPlans.frame(p, whole, x, z);
                        int mx = (int) Math.floor(f.markX(p, x)), my = (int) Math.floor(f.markY(p, z));
                        assertTrue(mx >= 0 && mx < FloorPlans.SIZE && my >= FloorPlans.TITLE && my < FloorPlans.SIZE,
                                p.id() + " 화살표가 지도 밖: " + mx + ", " + my);
                        if (whole) continue;
                        FloorPlans.draw(p, f, out);
                        assertEquals(p.near().at((int) (p.across(x) * p.scale()), (int) (p.down(z) * p.scale()) + FloorPlans.TITLE),
                                out[my * FloorPlans.SIZE + mx], p.id() + " " + x + ", " + z);
                    }
                }
            }
        }
    }

    /** 식당 지도는 남쪽(현관)이 위로 오게 돌려 놓았다. 그림과 화살표가 함께 돌아야 한다 */
    @Test
    void theCafeteriaIsTurnedUpsideDown() {
        FloorPlans.Plan p = FloorPlans.at(395.5, -25, 110.5);
        assertTrue(p.turned());
        assertEquals(4, FloorPlans.all().stream().filter(q -> q.id().startsWith("main_") && !q.turned()).count());
        assertTrue(p.down(141.5) < 5, "현관(남쪽)이 위");
        assertTrue(p.across(411.5) < 5, "조리실(동쪽)이 왼쪽");
        byte porch = colorAt(p, 385.5, 139.5), hall = colorAt(p, 385.5, 100.5);
        assertNotEquals(porch, hall);
        assertEquals(porch, p.near().at(p.near().width() / 2 + 20, FloorPlans.TITLE + 10), "그림의 위쪽이 현관");
        assertEquals(hall, p.near().at(p.near().width() - 30, p.near().height() - 30), "그림의 아래쪽이 식당");
        assertEquals(FloorMapRenderer.direction(180), FloorMapRenderer.direction(p.turn(0)), "남쪽을 보면 위");
        assertEquals(FloorMapRenderer.direction(90), FloorMapRenderer.direction(p.turn(-90)), "동쪽을 보면 왼쪽");
    }

    @Test
    void destinationFollowsTheFrameAndPointsUpstairs() {
        var here = new org.bukkit.Location(null, 300.5, -34, 116.5);
        var plan = FloorPlans.at(300.5, -34, 116.5);
        var upstairs = new QuestDestination("본관 2층", 302.5, -29, 116.5);
        assertEquals(8, upstairs.direction(plan, here));
        var near = FloorPlans.frame(plan, false, here.getX(), here.getZ());
        assertEquals(2 * plan.scale(), near.markX(plan, upstairs.x()) - near.markX(plan, here.getX()));
        var cafeteria = FloorPlans.at(395.5, -25, 110.5);
        for (boolean whole : new boolean[]{false, true}) {
            var frame = FloorPlans.frame(cafeteria, whole, 395.5, 110.5);
            assertTrue(frame.markX(cafeteria, 405.5) < frame.markX(cafeteria, 395.5));
            assertTrue(frame.markY(cafeteria, 114.5) < frame.markY(cafeteria, 110.5));
        }
    }

    private static byte colorAt(FloorPlans.Plan p, double x, double z) {
        return p.near().at((int) (p.across(x) * p.scale()), (int) (p.down(z) * p.scale()) + FloorPlans.TITLE);
    }

    @Test
    void arrowPointsWhereThePlayerLooks() {
        assertEquals(0, FloorMapRenderer.direction(0));      // 남
        assertEquals(4, FloorMapRenderer.direction(90));     // 서
        assertEquals(8, FloorMapRenderer.direction(180));    // 북
        assertEquals(12, FloorMapRenderer.direction(-90));   // 동
        assertEquals(-128, FloorMapRenderer.coordinate(0));
        assertEquals(0, FloorMapRenderer.coordinate(64));
        assertEquals(127, FloorMapRenderer.coordinate(128));
    }
}
