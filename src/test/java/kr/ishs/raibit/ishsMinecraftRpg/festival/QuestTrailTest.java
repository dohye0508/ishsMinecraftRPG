package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.*;

/** 받은 의뢰를 저절로 고르는 순서와, NPC 쪽으로 이어지는 빛 점선의 모양 */
class QuestTrailTest {
    private static final List<SchoolQuests.Offer> OFFERS = SchoolQuests.parse(
            yaml("festival-quests.yml"),
            yaml("items.yml").getConfigurationSection("items").getKeys(false),
            yaml("npcs.yml").getConfigurationSection("npcs").getKeys(false));

    private static YamlConfiguration yaml(String file) {
        return YamlConfiguration.loadConfiguration(Path.of("configs", "ishsMinecraftRpg", file).toFile());
    }

    /** 의뢰 목록이 ids 로 바뀐 1초 뒤의 순서 */
    private static List<String> received(List<String> before, String... ids) {
        var now = new LinkedHashSet<>(List.of(ids));
        return QuestRoute.received(before, now, QuestRoute.active(OFFERS, now, "WIN", false), "WIN");
    }

    private static String current(List<String> received, Set<String> closed, String... ids) {
        var offer = QuestRoute.current(
                received, QuestRoute.active(OFFERS, Set.of(ids), "WIN", false), o -> !closed.contains(o.id()));
        return offer == null ? null : offer.id();
    }

    @Test
    void theNewestQuestIsFollowedAndTheOneBeforeTakesOver() {
        List<String> order = received(List.of(), "pond_shard");
        order = received(order, "pond_shard", "changbong_club_piece");
        order = received(order, "pond_shard", "changbong_club_piece", "hose_shard");
        assertEquals(List.of("pond_shard", "changbong_club_piece", "hose_shard"), order);
        assertEquals("hose_shard", current(order, Set.of(), "pond_shard", "changbong_club_piece", "hose_shard"));

        order = received(order, "pond_shard", "changbong_club_piece");
        assertEquals("changbong_club_piece", current(order, Set.of(), "pond_shard", "changbong_club_piece"));
        // 이번 경기에 더 할 수 없는 의뢰는 건너뛴다
        assertEquals("pond_shard", current(order, Set.of("changbong_club_piece"), "pond_shard", "changbong_club_piece"));
        // 끝낸 의뢰를 다시 받으면 가장 최근 의뢰가 된다
        assertEquals(List.of("pond_shard", "changbong_club_piece", "hose_shard"),
                received(order, "hose_shard", "pond_shard", "changbong_club_piece"));
    }

    @Test
    void theClubsOwnQuestIsFollowedOnlyWhenNothingElseWasReceived() {
        List<String> order = received(List.of());
        assertTrue(order.isEmpty());
        assertEquals("win_blackhole", current(order, Set.of()));
        assertEquals("win_can", current(order, Set.of("win_blackhole")));
        assertNull(current(order, Set.of("win_blackhole", "win_can")));

        order = received(order, "hose_shard");
        assertEquals("hose_shard", current(order, Set.of(), "hose_shard"));
        // 직접 고른 동아리 의뢰는 새 의뢰를 받을 때까지 남는다
        order = received(List.of("hose_shard", "win_can"), "hose_shard");
        assertEquals("win_can", current(order, Set.of(), "hose_shard"));
        order = received(order, "hose_shard", "pond_shard");
        assertEquals("pond_shard", current(order, Set.of(), "hose_shard", "pond_shard"));
    }

    private static final Vector FEET = new Vector(100, -34, 100);

    /** 남쪽(+Z)을 보는 사람 앞의 점들 */
    private static List<Vector> path(Vector target) {
        return QuestTrail.path(FEET, 1.62, 0, target, QuestTrail.FRONT, dot -> true);
    }

    @Test
    void dotsLeadStraightAheadToAnNpcOnTheSameFloor() {
        var dots = path(new Vector(100, -34, 140));
        assertEquals(QuestTrail.DOTS, dots.size());
        double reach = dots.getLast().getZ() - FEET.getZ();
        assertTrue(reach > 6 && reach <= 8, "끝점까지 " + reach);
        for (Vector dot : dots) {
            assertEquals(100, dot.getX(), 1e-6);
            assertTrue(dot.getY() > -34 + 0.8 && dot.getY() < -34 + 1.3, dot.toString());
        }
    }

    @Test
    void dotsClimbOrSinkWhenTheNpcIsOnAnotherFloor() {
        var up = path(new Vector(100, -29, 140));
        var down = path(new Vector(100, -39, 140));
        for (int i = 1; i < QuestTrail.DOTS; i++) {
            assertTrue(up.get(i).getY() > up.get(i - 1).getY());
            assertTrue(down.get(i).getY() < down.get(i - 1).getY());
        }
        // 높이 3칸인 방의 천장과 바닥 사이에 머문다
        for (var dots : List.of(up, down))
            for (Vector dot : dots) assertTrue(dot.getY() > -34 && dot.getY() < -31, dot.toString());
        // 바로 위층에 있으면 제자리에서 올라간다
        var above = path(new Vector(100, -29, 101.5));
        assertEquals(QuestTrail.DOTS, above.size());
        assertEquals(101.5, above.getLast().getZ(), 1e-6);
    }

    @Test
    void dotsBendTowardAnNpcBehindThePlayer() {
        var dots = path(new Vector(80, -34, 60));
        assertTrue(dots.getFirst().getZ() > 101, "첫 점은 눈앞에 있어야 합니다");
        assertTrue(dots.getLast().getZ() < dots.getFirst().getZ() && dots.getLast().getX() < 99);
    }

    @Test
    void theTrailEndsAtTheNpc() {
        assertTrue(QuestTrail.arrived(FEET, new Vector(100, -34, 102.9)));
        assertFalse(QuestTrail.arrived(FEET, new Vector(100, -34, 103.1)));
        assertFalse(QuestTrail.arrived(FEET, new Vector(100, -29, 100)));
        var dots = path(new Vector(100, -34, 105));
        assertTrue(dots.size() < QuestTrail.DOTS && dots.getLast().getZ() <= 104, dots.toString());
    }

    @Test
    void threeDotsStayInFrontOfANearbyWall() {
        var dots = QuestTrail.path(FEET, 1.62, 0, new Vector(100, -34, 140), 0.5, dot -> dot.getZ() < 101);
        assertEquals(QuestTrail.DOTS, dots.size());
        assertTrue(dots.get(2).getZ() < 101, dots.toString());
    }
}
