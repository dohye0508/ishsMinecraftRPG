package kr.ishs.raibit.ishsMinecraftRpg.zone;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ZonesTest {

    /** 10×10 칸짜리 막힌 건물 하나와, 그것을 둘러싼 마당 */
    private static final String SMALL = """
            outside-name: "밖"
            zones:
              shop:
                name: "가게"
                enter: false
                polygons:
                  - [[10, 10], [20, 10], [20, 20], [10, 20]]
              yard:
                polygons:
                  - [[0, 0], [30, 0], [30, 30], [0, 30]]
            """;

    @BeforeEach
    void loadShipped() {
        Zones.load(TestSupport.plugin("zones.yml"), null);
    }

    private static void loadSmall(String text, List<String> warnings) throws Exception {
        YamlConfiguration c = new YamlConfiguration();
        c.loadFromString(text);
        Logger log = Logger.getLogger("zones-test-" + System.nanoTime());
        log.setUseParentHandlers(false);
        log.addHandler(new Handler() {
            @Override public void publish(LogRecord r) { warnings.add(r.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });
        Zones.load(c, log);
    }

    private static String id(double x, double z) { return Zones.at(x, z).id(); }

    @Test
    void shippedZonesCoverTheBuildings() {
        assertEquals("main", id(300, 130));
        assertEquals("main", id(250, 125), "본관 서쪽");
        assertEquals("new_wing", id(165, 95));
        assertEquals("lab", id(260, 78));
        assertEquals("cafeteria", id(395, 120));
        assertEquals("dormitory", id(330, 70));
        assertEquals("school_outside", id(168, 150), "운동장");
        assertEquals("other_building", id(298, 320), "학교 밖 건물");
        assertEquals(Zones.OUTSIDE, id(300, 199), "학교 앞 도로");
        assertEquals(Zones.OUTSIDE, id(-500, 900), "바다");
    }

    @Test
    void onlyTheDormitoryAndBuildingsThatAreNotTheSchoolsAreClosed() {
        assertEquals(List.of("dormitory", "other_building"),
                Zones.all().stream().filter(z -> !z.enter()).map(Zones.Zone::id).collect(Collectors.toList()));
    }

    @Test
    void aClosedZoneCanHaveItsOwnMessage() throws Exception {
        assertTrue(Zones.at(330, 70).message().contains("사감쌤"));
        assertNull(Zones.at(298, 320).message(), "없으면 messages.yml 의 zone.blocked 를 쓴다");
        loadSmall(SMALL.replace("enter: false", "enter: false\n    message: \"&c닫힘\""), new java.util.ArrayList<>());
        assertEquals("&c닫힘", Zones.at(15, 15).message());
        assertNull(Zones.at(1, 1).message());
    }

    /** 스폰, NPC, 포털, 거점처럼 게임에 꼭 필요한 자리가 막힌 구역에 들어 있으면 안 된다 */
    @Test
    void placesPlayersNeedAreNotInsideClosedZones() {
        YamlConfiguration config = TestSupport.plugin("config.yml");
        open("최초 스폰", config.getDouble("spawn.first.x"), config.getDouble("spawn.first.z"));
        ConfigurationSection npcs = TestSupport.plugin("npcs.yml").getConfigurationSection("npcs");
        for (String key : npcs.getKeys(false))
            open("NPC " + key, npcs.getDouble(key + ".location.x"), npcs.getDouble(key + ".location.z"));
        YamlConfiguration festival = TestSupport.plugin("festival.yml");
        List<Integer> portal = festival.getIntegerList("portal");
        open("portal", portal.get(0), portal.get(2));
        for (java.util.Map<?, ?> book : festival.getMapList("library-books")) {
            List<?> at = (List<?>) book.get("at");
            open("독서대 " + book.get("title"), (Integer) at.get(0), (Integer) at.get(2));
        }
        ConfigurationSection bases = festival.getConfigurationSection("bases");
        for (String club : bases.getKeys(false)) {
            List<Integer> home = bases.getIntegerList(club + ".home");
            open("거점 " + club, home.get(0), home.get(2));
        }
    }

    private static void open(String what, double x, double z) {
        assertTrue(Zones.at(x, z).enter(), what + " (" + x + ", " + z + ") 이 들어갈 수 없는 구역 안에 있습니다");
    }

    @Test
    void judgesByWholeBlocksAndPrefersTheZoneWrittenFirst() throws Exception {
        loadSmall(SMALL, new java.util.ArrayList<>());
        assertEquals("shop", id(10.0, 10.0));
        assertEquals("shop", id(19.99, 19.99));
        assertEquals("yard", id(20.0, 15.0));
        assertEquals("yard", id(9.99, 15.0));
        assertEquals(Zones.OUTSIDE, id(30.0, 15.0));
        assertEquals("밖", Zones.at(-1, 0).name());
        assertEquals("yard", Zones.at(1, 1).name(), "이름이 없으면 ID");
    }

    @Test
    void stopsAtTheWallAndSlidesAlongIt() throws Exception {
        loadSmall(SMALL, new java.util.ArrayList<>());
        assertNull(Zones.stop(5, 5, 6, 6), "바깥에서 바깥으로");
        assertNull(Zones.stop(15, 15, 16, 15), "이미 안에 있으면 여기서 다루지 않는다");
        assertNull(Zones.stop(15, 15, 5, 15), "나가는 것은 막지 않는다");
        assertArrayEquals(new double[]{9.9, 15.4}, Zones.stop(9.9, 15, 10.2, 15.4), 1e-9, "동쪽은 막고 남쪽으로는 움직인다");
        assertArrayEquals(new double[]{15.4, 9.9}, Zones.stop(15, 9.9, 15.4, 10.2), 1e-9);
        assertArrayEquals(new double[]{10.1, 9.9}, Zones.stop(9.9, 9.9, 10.1, 10.1), 1e-9, "모서리로 뛰어들면 한쪽으로 비켜난다");
    }

    @Test
    void neverEndsUpInsideWhateverTheDirection() {
        for (int x = 20; x < 545; x += 3) {
            for (int z = 0; z < 400; z += 3) {
                if (!Zones.at(x, z).enter()) continue;
                for (int dx = -1; dx <= 1; dx++) {
                    for (int dz = -1; dz <= 1; dz++) {
                        double[] s = Zones.stop(x, z, x + dx, z + dz);
                        if (s != null) assertTrue(Zones.at(s[0], s[1]).enter());
                        else assertTrue(Zones.at(x + dx, z + dz).enter());
                    }
                }
            }
        }
    }

    @Test
    void warnsAboutBrokenPolygonsAndSkipsThatZone() throws Exception {
        List<String> warnings = new java.util.ArrayList<>();
        loadSmall(SMALL.replace("[20, 20], [10, 20]]", "[20, 스물]]"), warnings);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("shop"));
        assertEquals("yard", id(15, 15));
    }

    @Test
    void gridMatchesPolygonLookupAndVersionIncrements() throws Exception {
        long before = Zones.version();
        Zones.load(TestSupport.plugin("zones.yml"), null);
        assertTrue(Zones.version() > before);

        for (int x = -10; x <= 560; x++) {
            for (int z = -10; z <= 420; z++) {
                assertEquals(
                        Zones.polygonLookup(x + 0.5, z + 0.5).id(),
                        Zones.at(x + 0.5, z + 0.5).id(),
                        "mismatch at (" + x + ", " + z + ")");
            }
        }
        assertEquals(Zones.OUTSIDE, Zones.at(-100_000.0, 200_000.0).id());
        assertEquals(Zones.OUTSIDE, Zones.at(1e12, -1e12).id());
    }
}
