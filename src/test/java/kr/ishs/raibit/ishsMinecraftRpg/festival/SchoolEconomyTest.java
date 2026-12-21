package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.*;

/**
 * 자원 단계(야생 재료 → 학교 특수 자원 → 특수·전설 아이템)가 설정 파일에 지켜지는지 검사한다.
 * 수치가 아니라 구조를 본다: 기획팀이 비용을 바꿔도 단계를 건너뛰지 않으면 통과한다.
 */
class SchoolEconomyTest {
    private static final Set<String> ITEMS = PacingModelTest.ITEMS, STATIONS = PacingModelTest.STATIONS;
    private static final Set<String> RARE = Set.of("DIAMOND", "EMERALD");

    private static YamlConfiguration quests() {
        return TestSupport.plugin("festival-quests.yml");
    }

    private static Map<String, SchoolQuests.Offer> offers(YamlConfiguration config) {
        Map<String, SchoolQuests.Offer> out = new LinkedHashMap<>();
        for (SchoolQuests.Offer o : SchoolQuests.parse(config, ITEMS, STATIONS)) out.put(o.result(), o);
        return out;
    }

    private static Set<String> special() {
        YamlConfiguration q = quests();
        return SchoolQuests.specialResources(q, List.copyOf(offers(q).values()), ITEMS).keySet();
    }

    private static long count(Map<String, Integer> cost, Set<String> ids) {
        return cost.entrySet().stream().filter(e -> ids.contains(e.getKey())).mapToLong(Map.Entry::getValue).sum();
    }

    @Test
    void schoolSpecialResourcesComeOnlyFromSchoolNpcsAndCannotBeHoarded() {
        Set<String> special = special();
        assertTrue(special.size() >= 6 && special.size() <= 8, "학교 특수 자원은 6~8가지: " + special);
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        Set<String> stations = new HashSet<>();
        for (String id : special) {
            SchoolQuests.Offer o = offers.get(id);
            assertTrue(o.team().isEmpty(), id + " 는 모든 동아리가 받는다");
            assertTrue(o.cost().keySet().stream().allMatch(k -> Material.getMaterial(k) != null), id + " 재료는 야생 재료만");
            assertTrue(o.limit().teamCooldownSeconds() > 0 && o.limit().perTeam() > 0,
                    id + " 는 팀 대기 시간과 경기당 팀 횟수가 있어야 한 팀이 쌓아 두지 못한다");
            stations.add(o.station());
            assertTrue(offers.values().stream().anyMatch(other -> other.team().length() > 0 && other.cost().containsKey(id)),
                    id + " 를 쓰는 동아리 특수 아이템이 있다");
        }
        assertEquals(special.size(), stations.size(), "특수 자원마다 다른 학교 NPC가 만든다");
        // Nothing in the wild turns into a special resource: the world never drops custom items.
        Set<String> drops = new HashSet<>(TestSupport.plugin("festival.yml").getStringList("resource-drops"));
        assertTrue(Collections.disjoint(drops, special));
    }

    @Test
    void clubItemsNeedSpecialResourcesAndEachHasItsOwnCost() {
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        Set<String> special = special();
        Set<Map<String, Integer>> seen = new HashSet<>();
        for (String weapon : settings.weapons.keySet()) {
            SchoolQuests.Offer o = offers.get(weapon);
            assertNotNull(o, weapon + " 의뢰가 없다");
            assertEquals(settings.weapons.get(weapon), o.team(), weapon + " 는 그 동아리만 받는다");
            long resources = count(o.cost(), special);
            assertTrue(resources >= 1, weapon + " 는 학교 특수 자원이 필요하다");
            assertTrue(o.cost().keySet().stream().anyMatch(k -> Material.getMaterial(k) != null), weapon + " 는 광물도 필요하다");
            if (PacingModel.planned(settings.siege.get(weapon), 6) >= 30)
                assertTrue(resources >= 2, weapon + " 처럼 피해가 큰 아이템은 특수 자원이 둘 이상");
            assertTrue(seen.add(o.cost()), weapon + " 의 비용이 다른 아이템과 똑같다");
            assertNotEquals(Map.of("RAW_IRON", 4), o.cost());
        }
    }

    @Test
    void legendPiecesAreExpensiveAndTheLibrarianStillCombinesThem() {
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        Set<String> special = special();
        for (String legend : settings.legendary) {
            SchoolQuests.Offer combine = offers.get(legend);
            assertEquals("festival_librarian", combine.station(), legend + " 는 사서가 엮는다");
            assertEquals(2, combine.cost().size(), legend + " 는 조각 두 개를 엮는다");
            assertTrue(combine.limit().opensAtMinute() > 0 && combine.limit().perTeam() == 1, legend + " 는 후반에 팀마다 한 번");
            for (String piece : combine.cost().keySet()) {
                SchoolQuests.Offer p = offers.get(piece);
                assertNotNull(p, piece + " 조각 의뢰가 없다");
                assertTrue(count(p.cost(), special) >= 2, piece + " 는 특수 자원이 여럿 필요하다");
                assertTrue(count(p.cost(), RARE) >= 1, piece + " 는 다이아몬드나 에메랄드가 필요하다");
                assertTrue(p.limit().opensAtMinute() > 0, piece + " 는 경기 중반부터 열린다");
                assertTrue(p.limit().opensAtMinute() < combine.limit().opensAtMinute(), "조각이 조합보다 먼저 열린다");
            }
        }
    }

    @Test
    void wisdomQuestKeysStayForTheLibrarySecretPullRequest() {
        ConfigurationSection all = quests().getConfigurationSection("quests");
        for (String key : List.of("ahn_wisdom", "park_wisdom", "legend_wisdom"))
            assertTrue(all.isConfigurationSection(key), key + " 키는 #7 의 secret 표시가 붙는 자리라 이름을 바꾸지 않는다");
        // The library secret hides the wisdom legend; special resource lore must not give it away.
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        for (String id : special())
            for (String line : items.getStringList(id + ".lore"))
                for (String name : List.of("안지혜", "박지혜", "지혜지혜"))
                    assertFalse(line.contains(name), id + " 설명에 숨겨진 전설의 이름이 있다: " + line);
    }

    @Test
    void aLostLegendPieceCanBeMadeAgainInTheSameRound() {
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        for (String legend : TestSupport.plugin("festival.yml").getStringList("legendary"))
            for (String piece : offers.get(legend).cost().keySet()) {
                int perTeam = offers.get(piece).limit().perTeam();
                assertTrue(perTeam == 0 || perTeam > 1, piece + " 를 잃어버리면 그 경기에서 " + legend + " 을 만들 수 없다");
                assertNotEquals("LEAD", items.getString(piece + ".material"), piece + " 는 동물을 우클릭하면 없어진다");
            }
    }

    @Test
    void questsDoNotNeedCropsThatTakeMostOfARoundToGrow() {
        Set<String> slow = Set.of("WHEAT", "CARROT", "POTATO", "BEETROOT", "NETHER_WART", "HAY_BLOCK", "BREAD");
        offers(quests()).forEach((id, o) ->
                assertTrue(Collections.disjoint(o.cost().keySet(), slow), id + " 는 야생에서 바로 얻는 재료를 쓴다: " + o.cost()));
    }

    @Test
    void specialResourceItemsCannotBeUsedUpByAccident() {
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        Set<String> risky = Set.of("POTION", "GLASS_BOTTLE", "BUCKET", "MILK_BUCKET", "WATER_BUCKET", "ENDER_PEARL",
                "SNOWBALL", "EGG", "MAP", "WRITABLE_BOOK", "NAME_TAG", "LEAD", "BONE_MEAL", "INK_SAC", "GLOW_INK_SAC",
                "MUSHROOM_STEW", "RABBIT_STEW", "BEETROOT_SOUP", "SUSPICIOUS_STEW", "STRING", "FLINT_AND_STEEL");
        for (String id : special()) {
            String material = items.getString(id + ".material");
            assertNotNull(Material.getMaterial(material), id);
            assertFalse(risky.contains(material), id + " 의 재질 " + material + " 은 우클릭으로 써 버리거나 바뀔 수 있다");
            assertFalse(material.endsWith("_BLOCK") || material.endsWith("_PLANKS") || material.endsWith("_LOG"),
                    id + " 의 재질 " + material + " 은 설치될 수 있다");
        }
    }

    @Test
    void everySchoolQuestNpcOpensItsMenuFromItsConversation() {
        YamlConfiguration main = TestSupport.yaml(TestSupport.betonQuest("main.yml").toPath());
        ConfigurationSection actions = main.getConfigurationSection("actions");
        ConfigurationSection npcs = TestSupport.plugin("npcs.yml").getConfigurationSection("npcs");
        Set<String> stations = new TreeSet<>();
        offers(quests()).values().forEach(o -> stations.add(o.station()));
        for (String station : stations) {
            String action = "festival_" + station;
            assertEquals("command 축제의뢰 %player% " + station, actions.getString(action), "main.yml 의 " + action);
            String conversation = npcs.getString(station + ".conversation", station);
            YamlConfiguration conv = TestSupport.yaml(TestSupport.betonQuest("conversations/" + conversation + ".yml").toPath());
            ConfigurationSection options = conv.getConfigurationSection("conversations." + conversation + ".NPC_options");
            assertNotNull(options, conversation);
            assertTrue(options.getKeys(false).stream().anyMatch(k -> action.equals(options.getString(k + ".actions"))),
                    conversation + " 대화에서 " + action + " 로 의뢰 창을 연다");
        }
    }

    @Test
    void plannerMistakesInTheEconomyAreRejected() {
        String[][] broken = {
                {"quests.school_ramen.team", "LOGIC"}, // a special resource for one club only
                {"quests.school_ramen.cost", "lab_report"}, // a special resource made from another
                {"special-resources", "school_ramen"}, // not a list
                {"special-resources", "[unknown_item]"},
                {"quests.school_ramen.limit.per-team", "-2"},
                {"quests.school_ramen.limit.every", "60"},
                {"quests.school_ramen.limit.per-team", "0"}, // a special resource anyone can hoard
        };
        for (String[] b : broken) {
            YamlConfiguration q = quests();
            if (b[1].equals("lab_report")) q.set(b[0] + ".lab_report", 1);
            else if (b[1].equals("[unknown_item]")) q.set(b[0], List.of("unknown_item"));
            else if (b[1].matches("-?\\d+")) q.set(b[0], Integer.parseInt(b[1]));
            else q.set(b[0], b[1]);
            assertThrows(IllegalArgumentException.class, () -> {
                var parsed = SchoolQuests.parse(q, ITEMS, STATIONS);
                SchoolQuests.specialResources(q, parsed, ITEMS);
            }, String.join(" = ", b));
        }
    }

    @Test
    void anOlderServerFileKeepsItsOldRecipesAfterAJarOnlyUpgrade() throws Exception {
        // The server still has the previous festival-quests.yml and items.yml; the jar brings new defaults.
        String old = """
                quests:
                  win_can:
                    npc: win_judge
                    team: WIN
                    cost: {RAW_IRON: 4}
                """;
        YamlConfiguration server = new YamlConfiguration();
        server.loadFromString(old);
        server.setDefaults(quests());
        Set<String> oldItems = new HashSet<>(ITEMS);
        oldItems.removeAll(special());
        var parsed = SchoolQuests.parse(server, oldItems, STATIONS);
        assertEquals(Map.of(), SchoolQuests.specialResources(server, parsed, oldItems),
                "기본값의 special-resources 를 빌려 와 서버를 멈추지 않는다");
    }

    @Test
    void reasonsAndLimitLinesReadNaturally() {
        var limit = new SchoolSupply.Limit(12, 240, 8, 2);
        var ok = new SchoolSupply.Check(null, 0, 3, 1);
        assertEquals("우리 팀 3/8 · 4분마다 하나 · 나 1/2 · 경기 12분부터", SchoolQuests.limitLine(limit, ok));
        assertEquals("270초마다 하나", SchoolQuests.limitLine(new SchoolSupply.Limit(0, 270, 0, 0), ok));
        assertNull(SchoolQuests.limitLine(SchoolSupply.Limit.NONE, ok));
        assertEquals("경기 시작 12분 뒤에 열립니다 (2:00 남음)",
                SchoolQuests.reason(new SchoolSupply.Check(SchoolSupply.Block.NOT_OPEN, 119_001, 0, 0), limit));
        assertEquals("우리 팀이 방금 받았습니다. 0:01 뒤에 다시 받을 수 있습니다",
                SchoolQuests.reason(new SchoolSupply.Check(SchoolSupply.Block.TEAM_COOLDOWN, 1, 0, 0), limit), "0:00 으로 보이지 않는다");
        assertEquals("이번 경기에 우리 팀이 받을 수 있는 8번을 모두 받았습니다",
                SchoolQuests.reason(new SchoolSupply.Check(SchoolSupply.Block.TEAM_CAP, 0, 8, 0), limit));
        assertEquals("이번 경기에 한 사람이 받을 수 있는 2번을 모두 받았습니다",
                SchoolQuests.reason(new SchoolSupply.Check(SchoolSupply.Block.PLAYER_CAP, 0, 1, 2), limit));
    }
}
