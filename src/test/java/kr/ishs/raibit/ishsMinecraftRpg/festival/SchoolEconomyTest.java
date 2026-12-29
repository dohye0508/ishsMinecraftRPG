package kr.ishs.raibit.ishsMinecraftRpg.festival;

import static org.junit.jupiter.api.Assertions.*;

import kr.ishs.raibit.ishsMinecraftRpg.TestSupport;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.*;

/** 특수 아이템·전설 아이템 기획집의 재료, NPC, 거점 피해가 설정 파일에 그대로 있는지 검사한다. */
class SchoolEconomyTest {
    private static final Set<String> ITEMS = PacingModelTest.ITEMS, STATIONS = PacingModelTest.STATIONS;

    private static YamlConfiguration quests() {
        return TestSupport.plugin("festival-quests.yml");
    }

    private static Map<String, SchoolQuests.Offer> offers(YamlConfiguration config) {
        Map<String, SchoolQuests.Offer> out = new LinkedHashMap<>();
        for (SchoolQuests.Offer o : SchoolQuests.parse(config, ITEMS, STATIONS)) out.put(o.id(), o);
        return out;
    }

    /** Every custom item another quest asks for: legend pieces and the steps toward them. */
    private static Set<String> ingredients() {
        Set<String> out = new TreeSet<>();
        offers(quests()).values().forEach(o -> o.cost().keySet().stream().filter(ITEMS::contains).forEach(out::add));
        return out;
    }

    /** A quest file with one school special resource, which the bundled one no longer has. */
    private static YamlConfiguration withSpecialResource() {
        YamlConfiguration q = quests();
        q.set("special-resources", List.of("school_ramen"));
        q.set("quests.school_ramen.npc", "ramen_student");
        q.createSection("quests.school_ramen.cost", Map.of("COAL", 4));
        q.set("quests.school_ramen.limit.per-team", 8);
        return q;
    }

    @Test
    void trackingFollowsMissingPiecesAndRespectsQuestVisibility() {
        var byId = offers(quests());
        var all = List.copyOf(byId.values());
        var selected = Set.of("changbong_club_piece", "ahn_wisdom", "logic_pi");
        var active = QuestRoute.active(all, selected, "WIN", false);
        assertTrue(active.contains(byId.get("win_blackhole")));
        assertFalse(active.contains(byId.get("logic_pi")));
        assertFalse(active.contains(byId.get("ahn_wisdom")));
        assertTrue(QuestRoute.active(all, selected, "WIN", true).contains(byId.get("ahn_wisdom")));

        var legend = byId.get("legend_changbong");
        assertEquals("ramen_student", QuestRoute.next(all, List.of(legend), legend, Map.of(), "WIN", false).station());
        assertEquals("monkey", QuestRoute.next(all, active, legend, Map.of(), "WIN", false).station());
        var ramen = byId.get("changbong_club_piece");
        assertEquals("monkey", QuestRoute.next(all, active, ramen, Map.of(), "WIN", false).station());
        assertEquals("ramen_student", QuestRoute.next(all, active, ramen, Map.of("mystery_ramen_bag", 1), "WIN", false).station());
        assertEquals(ramen, QuestRoute.next(all, active, ramen, Map.of("tasty_ramen", 1), "WIN", false).offer());

        var win = byId.get("win_blackhole");
        assertEquals("jeong_taeung", QuestRoute.next(all, active, win, Map.of("hanbi_shard", 1), "WIN", false).station());
        assertEquals(win, QuestRoute.next(all, active, win, win.cost(), "WIN", false).offer());
    }

    @Test
    void everyClubItemFollowsThePlanningBook() {
        record Plan(String team, String npc, String title, int damage, Map<String, Integer> cost) {}
        Map<String, Plan> book = new LinkedHashMap<>();
        book.put("win_blackhole", new Plan("WIN", "", "세 명의 검정", 120,
                Map.of("hanbi_shard", 1, "taeung_shard", 1, "songhyeon_shard", 1)));
        book.put("win_can", new Plan("WIN", "incheon_science_cat", "깡통을 멀리멀리", 90, Map.of("FISH_BUCKET", 1)));
        book.put("plu_rocket", new Plan("PLUTONIUM", "an_ukhyeon", "슈우...웅...털썩", 150,
                Map.of("GUNPOWDER", 1, "FLINT", 1, "IRON_INGOT", 1)));
        book.put("plu_craft", new Plan("PLUTONIUM", "lee_doyun", "오늘도 공작을 해볼까?", 50,
                Map.of("STONE_HOE", 1, "STONE_PICKAXE", 1, "STONE_SWORD", 1, "COAL", 1)));
        book.put("lottol_award", new Plan("LOTTOL", "kim_gyeongmin", "은퇴해야겠다", 150, Map.of("IRON_SWORD", 1)));
        book.put("lottol_pipette", new Plan("LOTTOL", "lee_minhyeong", "이거 잘 쓰는지 수행 볼 거예요", 50,
                Map.of("COOKED_BEEF", 2, "COOKED_PORKCHOP", 2)));
        book.put("quasar_bucket", new Plan("QUASAR", "baek_jihun", "첨벙첨벙...", 170, Map.of("WATER_BUCKET", 1)));
        book.put("quasar_lens", new Plan("QUASAR", "jeong_doyun", "쓱싹쓱싹...", 60,
                Map.of("GLASS", 3, "WATER_BOTTLE", 1, "PAPER", 1)));
        book.put("tnt_rust", new Plan("TNT", "kim_seungchan", "...이게 우리 학교의 30년 전통?", 130,
                Map.of("IRON_INGOT", 1, "GLASS_BOTTLE", 1)));
        book.put("tnt_duck", new Plan("TNT", "won_dagyeong", "나는 꿈을 꾸었죠", 70, Map.of("FEATHER", 3)));
        book.put("logic_chip", new Plan("LOGIC", "bae_yun", "도박장을 열어버리지", 140, Map.of("IRON_NUGGET", 10)));
        book.put("logic_pi", new Plan("LOGIC", "kim_ilgyu", "3.1415926535...", 90,
                Map.of("SUGAR", 3, "APPLE", 1, "FURNACE", 1)));

        Map<String, SchoolQuests.Offer> offers = offers(quests());
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        assertEquals(1000, settings.health);
        assertEquals(book.keySet(), settings.weapons.keySet().stream().collect(java.util.stream.Collectors.toSet()));
        book.forEach((id, plan) -> {
            SchoolQuests.Offer o = offers.get(id);
            assertNotNull(o, id);
            assertEquals(plan.team, settings.weapons.get(id), id);
            assertTrue(o.assignedTo(plan.team), id + " 는 부원에게 자동으로 배부된다");
            assertEquals(plan.npc, o.station(), id);
            assertEquals(plan.title, o.title(), id);
            assertEquals(plan.cost, o.cost(), id);
            assertEquals(plan.damage, PacingModel.planned(settings.siege.get(id), 6), id + " 거점 피해");
        });
        assertEquals(Map.of("BUCKET", 1), offers.get("win_can").returns(), "빈 양동이를 돌려준다");
    }

    @Test
    void itemTextTellsTheRealDamage() {
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        for (String id : settings.weapons.keySet()) {
            String lore = String.join("\n", items.getStringList(id + ".lore"));
            assertTrue(lore.startsWith(settings.weapons.get(id) + " 전용"), id);
            assertTrue(lore.contains(PacingModel.planned(settings.siege.get(id), 6) + " 피해")
                    || lore.contains("총 " + PacingModel.planned(settings.siege.get(id), 6)), id + ": " + lore);
            int range = (int) settings.siege.get(id).radius();
            if (settings.siege.get(id).type() == SiegeAbility.Type.THROW)
                assertTrue(lore.contains("최대 " + range + "칸"), id + ": " + lore);
        }
    }

    @Test
    void blackWoolGivesFiveShardsAndWhiteWoolOne() {
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        Map.of("hanbi", "jo_hanbi", "taeung", "jeong_taeung", "songhyeon", "jeon_songhyeon").forEach((name, npc) -> {
            SchoolQuests.Offer black = offers.get(name + "_black"), white = offers.get(name + "_white");
            for (SchoolQuests.Offer o : List.of(black, white)) {
                assertEquals(npc, o.station());
                assertEquals("WIN", o.team());
                assertEquals(name + "_shard", o.result());
            }
            assertEquals(Map.of("BLACK_WOOL", 1), black.cost());
            assertEquals(5, black.amount());
            assertEquals(Map.of("WHITE_WOOL", 1), white.cost());
            assertEquals(1, white.amount());
        });
    }

    @Test
    void theThreeDarkOnesAreMerchantsAndTheBlackHoleIsCrafted() {
        List<SchoolQuests.Offer> offers = SchoolQuests.parse(quests(), ITEMS, STATIONS);
        assertTrue(SchoolQuests.merchants(quests(), offers).containsAll(Set.of("jo_hanbi", "jeong_taeung", "jeon_songhyeon")));
        List<String> pieces = List.of("songhyeon_shard", "hanbi_shard", "taeung_shard");
        assertEquals("win_blackhole", SchoolQuests.craftOf(offers, pieces).result());
        assertNull(SchoolQuests.craftOf(offers, List.of("hanbi_shard", "hanbi_shard", "taeung_shard")));
        assertNull(SchoolQuests.craftOf(offers, List.of("hanbi_shard", "taeung_shard")));
        // Ordinary echo shards have no item ID.
        assertNull(SchoolQuests.craftOf(offers, Arrays.asList(null, null, null)));
        for (String npc : List.of("jo_hanbi", "jeong_taeung", "jeon_songhyeon"))
            assertEquals("WIN", SchoolQuests.clubOf(offers, npc));
    }

    @Test
    void onlyActiveWinPlayersCanTradeForShards() {
        var config = quests();
        var offers = SchoolQuests.parse(config, ITEMS, STATIONS);
        for (String npc : List.of("jo_hanbi", "jeong_taeung", "jeon_songhyeon")) {
            var win = SchoolQuests.visible(offers, npc, "WIN", false);
            assertEquals(2, win.size(), npc);
            assertFalse(SchoolQuests.canTrade(false, false, win), npc + " 경기 전후");
            assertFalse(SchoolQuests.canTrade(false, true, win), npc + " 탈락 후");
            assertTrue(SchoolQuests.canTrade(true, true, win), npc);
            assertFalse(SchoolQuests.canTrade(true, true, SchoolQuests.visible(offers, npc, "TNT", false)), npc);
        }
        var logic = SchoolQuests.visible(offers, "bae_yun", "LOGIC", false);
        assertTrue(SchoolQuests.canTrade(false, false, logic));
        assertFalse(SchoolQuests.canTrade(false, true, logic));
    }

    /** 동아리 특수 아이템은 블랙홀처럼 첫 대화 뒤 상인이 된다. 거래 창에는 재료가 두 가지까지만 들어간다. */
    @Test
    void clubNpcsAreMerchantsWhenTheirMaterialsFitTheTradeWindow() {
        List<SchoolQuests.Offer> offers = SchoolQuests.parse(quests(), ITEMS, STATIONS);
        Set<String> merchants = SchoolQuests.merchants(quests(), offers);
        Set<String> windows = new TreeSet<>();
        for (SchoolQuests.Offer o : offers) {
            if (o.team().isEmpty() || o.craft()) continue;
            assertEquals(o.cost().size() <= 2, merchants.contains(o.station()), o.id());
            if (o.cost().size() > 2) windows.add(o.station());
        }
        assertEquals(Set.of("an_ukhyeon", "lee_doyun", "jeong_doyun", "kim_ilgyu"), windows);
        for (SchoolQuests.Offer o : offers)
            if (merchants.contains(o.station())) assertFalse(o.team().isEmpty(), o.id() + " 는 동아리 거래가 아닙니다");
    }

    @Test
    void merchantsAndCraftsRejectWhatTheirWindowsCannotShow() {
        for (var change : Map.<String, Object>of(
                "tnt_rust.cost.STONE", 1, "tnt_duck.cost.FEATHER", 65, "win_can.cost.FISH_BUCKET", 2,
                "tnt_duck.giver", "kim_ilgyu", "win_can.secret", true).entrySet()) {
            YamlConfiguration bad = quests();
            bad.set("quests." + change.getKey(), change.getValue());
            List<SchoolQuests.Offer> offers = SchoolQuests.parse(bad, ITEMS, STATIONS);
            assertThrows(IllegalArgumentException.class, () -> SchoolQuests.merchants(bad, offers), change.getKey());
        }
        YamlConfiguration nobody = quests();
        nobody.set("merchants", List.of("nobody"));
        assertThrows(IllegalArgumentException.class,
                () -> SchoolQuests.merchants(nobody, SchoolQuests.parse(nobody, ITEMS, STATIONS)));
        YamlConfiguration withNpc = quests();
        withNpc.set("quests.win_blackhole.npc", "jo_hanbi");
        assertThrows(IllegalArgumentException.class, () -> SchoolQuests.parse(withNpc, ITEMS, STATIONS));
    }

    @Test
    void onlyClubMembersTalkToAClubsOwnNpc() {
        List<SchoolQuests.Offer> offers = SchoolQuests.parse(quests(), ITEMS, STATIONS);
        for (SchoolQuests.Offer o : offers)
            if (!o.craft())
                assertEquals(o.team().isEmpty() ? null : o.team(), SchoolQuests.clubOf(offers, o.station()), o.station());
        assertNull(SchoolQuests.clubOf(offers, "nobody"));
    }

    @Test
    void legendsFollowThePlanningBook() {
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        Map<String, Set<String>> pieces = Map.of(
                "legend_changbong", Set.of("changbong_club_piece", "bongchang_spear_piece"),
                "legend_park", Set.of("hose_shard", "pond_shard"),
                "legend_wisdom", Set.of("ahn_wisdom", "park_wisdom"));
        assertEquals(pieces.keySet(), Set.copyOf(settings.legendary));
        pieces.forEach((legend, two) -> {
            SchoolQuests.Offer combine = offers.get(legend);
            assertEquals("festival_librarian", combine.station(), legend + " 는 사서가 엮는다");
            assertEquals(two, combine.cost().keySet());
            assertEquals(1, combine.limit().perMatch(), legend + " 는 한 경기에 단 하나");
            for (String piece : two) {
                assertEquals(SchoolSupply.Limit.NONE, offers.get(piece).limit(), piece + " 조각은 누구나 몇 번이든");
                assertTrue(offers.get(piece).team().isEmpty(), piece);
            }
        });
        // NPC who hands it out, NPC who takes the ingredients, ingredients.
        Map<String, List<Object>> steps = new LinkedHashMap<>();
        steps.put("changbong_club_piece", List.of("ramen_student", "vice_principal", Map.of("tasty_ramen", 1)));
        steps.put("tasty_ramen", List.of("", "ramen_student", Map.of("mystery_ramen_bag", 1, "WATER_BUCKET", 1)));
        steps.put("mystery_ramen_bag", List.of("", "monkey", Map.of("APPLE", 1)));
        steps.put("bongchang_spear_piece", List.of("", "kim_gyuwon", Map.of("student_1_sign", 1, "student_2_sign", 1,
                "student_3_sign", 1, "student_4_sign", 1, "student_5_sign", 1)));
        steps.put("student_3_sign", List.of("", "student_3", Map.of()));
        steps.put("hose_shard", List.of("wet_student", "park_yeonggwon", Map.of("broken_hose", 1)));
        steps.put("broken_hose", List.of("", "wet_student", Map.of("GRAVEL", 1, "DIRT", 1)));
        steps.put("pond_shard", List.of("", "park_serin", Map.of("GLASS_BOTTLE", 1, "LEATHER_BOOTS", 1)));
        steps.put("ahn_wisdom", List.of("rne_student", "ahn_jihye",
                Map.of("junwoo_apology", 1, "chaewon_apology", 1, "yongeun_apology", 1)));
        steps.put("junwoo_apology", List.of("", "lee_junwoo", Map.of("PAPER", 1)));
        steps.put("chaewon_apology", List.of("", "park_chaewon", Map.of("PAPER", 1)));
        steps.put("yongeun_apology", List.of("", "jo_yongeun", Map.of("PAPER", 1)));
        steps.put("park_wisdom", List.of("park_yunho", "park_jihye", Map.of("forbidden_photo", 1)));
        steps.put("forbidden_photo", List.of("", "park_yunho", Map.of("DIAMOND", 1)));
        steps.forEach((id, want) -> {
            SchoolQuests.Offer o = offers.get(id);
            assertEquals(want, List.of(o.giver(), o.station(), o.cost()), id);
        });
    }

    @Test
    void wisdomQuestKeysStayForTheLibrarySecretPullRequest() {
        ConfigurationSection all = quests().getConfigurationSection("quests");
        for (String key : List.of("ahn_wisdom", "park_wisdom", "legend_wisdom"))
            assertTrue(all.isConfigurationSection(key), key + " 키는 #7 의 secret 표시가 붙는 자리라 이름을 바꾸지 않는다");
        // The library secret hides the wisdom legend; ingredient lore must not give it away.
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        for (String id : ingredients())
            for (String line : items.getStringList(id + ".lore"))
                for (String name : List.of("안지혜 선생님", "박지혜 선생님", "지혜지혜"))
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
    void questIngredientsCannotBeUsedUpByAccident() {
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        Set<String> risky = Set.of("POTION", "GLASS_BOTTLE", "BUCKET", "MILK_BUCKET", "WATER_BUCKET", "ENDER_PEARL",
                "SNOWBALL", "EGG", "MAP", "WRITABLE_BOOK", "NAME_TAG", "LEAD", "BONE_MEAL", "INK_SAC", "GLOW_INK_SAC",
                "MUSHROOM_STEW", "RABBIT_STEW", "BEETROOT_SOUP", "SUSPICIOUS_STEW", "STRING", "FLINT_AND_STEEL");
        for (String id : ingredients()) {
            String material = items.getString(id + ".material");
            assertNotNull(Material.getMaterial(material), id);
            assertFalse(risky.contains(material), id + " 의 재질 " + material + " 은 우클릭으로 써 버리거나 바뀔 수 있다");
            assertFalse(material.endsWith("_BLOCK") || material.endsWith("_PLANKS") || material.endsWith("_LOG"),
                    id + " 의 재질 " + material + " 은 설치될 수 있다");
        }
    }

    @Test
    void everySchoolQuestNpcOpensItsMenuFromItsConversation() {
        YamlConfiguration main = TestSupport.betonQuestPackage();
        ConfigurationSection actions = main.getConfigurationSection("actions");
        ConfigurationSection npcs = TestSupport.plugin("npcs.yml").getConfigurationSection("npcs");
        Set<String> stations = new TreeSet<>();
        offers(quests()).values().forEach(o -> stations.addAll(List.of(o.station(), o.giver())));
        stations.remove("");
        stations.removeAll(DIALOGUE_STATIONS);
        stations.remove("festival_librarian");
        for (String station : stations) {
            String action = "festival_" + station;
            assertEquals("command 축제의뢰 %player% " + station, actions.getString(action), "main.yml 의 " + action);
            String conversation = npcs.getString(station + ".conversation", station);
            YamlConfiguration conv = TestSupport.yaml(TestSupport.betonQuest("conversations/" + conversation + ".yml").toPath());
            ConfigurationSection lines = conv.getConfigurationSection("conversations." + conversation + ".NPC_options");
            ConfigurationSection buttons = conv.getConfigurationSection("conversations." + conversation + ".player_options");
            assertNotNull(lines, conversation);
            assertNotNull(buttons, conversation);
            // A window opened by the line itself covers the line before anyone can read it.
            for (String line : lines.getKeys(false))
                assertFalse(lines.getString(line + ".actions", "").contains("festival_"),
                        conversation + " 의 " + line + " 대사가 창에 가려집니다. 창은 버튼(player_options)에서 여세요");
            Set<String> opening = new TreeSet<>();
            for (String button : buttons.getKeys(false))
                if (List.of(buttons.getString(button + ".actions", "").split(",")).contains(action)) opening.add(button);
            assertFalse(opening.isEmpty(), conversation + " 대화에서 " + action + " 로 의뢰 창을 연다");
            for (String button : opening)
                assertTrue(lines.getKeys(false).stream().anyMatch(
                                k -> List.of(lines.getString(k + ".pointers", "").split(",")).contains(button)),
                        conversation + " 의 " + button + " 버튼이 어느 대사에도 나오지 않습니다");
            if (SchoolQuests.clubOf(List.copyOf(offers(quests()).values()), station) == null) continue;
            // 동아리 NPC는 처음에는 이야기만 하고, 다음부터 거래한다
            assertEquals("meet_" + station, lines.getString("start.actions"), conversation);
            assertTrue(Collections.disjoint(opening, List.of(lines.getString("start.pointers", "").split(","))), conversation);
            assertTrue(lines.getString("trade.conditions", "").contains("met_" + station), conversation);
            for (String button : opening) assertEquals("[거래하기]", buttons.getString(button + ".text"), conversation);
        }
    }

    /** 의뢰 창 없이 대화 선택지로 재료를 건네는 NPC */
    private static final Set<String> DIALOGUE_STATIONS = Set.of("ramen_student", "monkey", "vice_principal",
            "kim_gyuwon", "student_1", "student_2", "student_3", "student_4", "student_5", "wet_student", "park_yeonggwon",
            "park_serin", "rne_student", "lee_junwoo", "park_chaewon", "jo_yongeun", "ahn_jihye", "park_yunho", "park_jihye");

    /**
     * 대화로 건네는 의뢰도 festival-quests.yml 과 같은 재료를 받고 같은 보상을 주는지. 창으로 여는 버튼이 함께 있으면
     * 두 방법의 진행이 어긋나므로 없어야 한다.
     */
    @Test
    void questsHandedInByTalkingMatchTheQuestFile() {
        YamlConfiguration pack = TestSupport.betonQuestPackage();
        ConfigurationSection actions = pack.getConfigurationSection("actions");
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        Set<String> dialogue = new TreeSet<>();
        for (SchoolQuests.Offer o : offers(quests()).values()) {
            if (!DIALOGUE_STATIONS.contains(o.station())) continue;
            dialogue.add(o.id());
            ConfigurationSection conv = TestSupport.yaml(TestSupport.betonQuest("conversations/" + o.station() + ".yml").toPath())
                    .getConfigurationSection("conversations." + o.station() + ".player_options");
            String give = "command 아이템지급 %player% " + o.result();
            List<String> exchanges = new ArrayList<>();
            for (String button : conv.getKeys(false))
                for (String action : conv.getString(button + ".actions", "").split(",")) {
                    assertFalse(action.startsWith("festival_"), o.station() + " 의 " + button + " 가 의뢰 창을 엽니다");
                    String folder = actions.getString(action, "");
                    if (!folder.startsWith("folder ")) continue;
                    List<String> parts = Arrays.stream(folder.split("\\s+")[1].split(",")).map(actions::getString).toList();
                    if (parts.contains(give)) exchanges.add(button);
                    else continue;
                    assertTrue(conv.getString(button + ".text").contains(o.cost().isEmpty() ? "받는다" : "건넨다"), button);
                    if (o.cost().isEmpty()) {
                        assertTrue(parts.stream().noneMatch(a -> a.startsWith("take ")), action);
                        continue;
                    }
                    String take = parts.stream().filter(a -> a.startsWith("take ")).findFirst().orElseThrow();
                    assertTrue(parts.indexOf(take) < parts.indexOf(give), action + " 는 재료를 먼저 받아야 합니다");
                    Map<String, Integer> taken = new HashMap<>();
                    Set<String> needed = new HashSet<>();
                    for (String ref : folder.substring(folder.indexOf("conditions:") + 11).split(","))
                        if (pack.getString("conditions." + ref, "").startsWith("item "))
                            needed.add(pack.getString("conditions." + ref).substring(5));
                    for (String part : take.substring(5).split(",")) {
                        String[] piece = part.split(":");
                        assertTrue(needed.contains(part), action + " 에 " + part + " 를 가졌는지 보는 조건이 없습니다");
                        String item = pack.getString("items." + piece[0]);
                        String material = item.split("\\s+")[1];
                        String id = item.contains(" name:none") ? material : items.getKeys(false).stream()
                                .filter(k -> item.contains("\"name:" + betonQuestName(items.getString(k + ".name")) + "\"")
                                        && material.equals(items.getString(k + ".material")))
                                .findFirst().orElseThrow(() -> new AssertionError("items.yml 에 없는 아이템: " + item));
                        taken.put(id, Integer.parseInt(piece[1]));
                    }
                    assertEquals(o.cost(), taken, action + " 가 받는 재료");
                }
            assertEquals(1, exchanges.size(), o.id() + " 를 주는 선택지: " + exchanges);
        }
        // 전설 조각과 그 재료는 모두 대화로 얻는다
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        Set<String> chain = new TreeSet<>();
        Deque<String> todo = new ArrayDeque<>(TestSupport.plugin("festival.yml").getStringList("legendary"));
        while (!todo.isEmpty())
            for (String id : offers.get(todo.pop()).cost().keySet())
                if (offers.containsKey(id) && chain.add(id)) todo.add(id);
        assertEquals(chain, dialogue);
    }

    /** 사서는 조각 둘을 가진 사람에게만 건네는 선택지를 보이고, 횟수와 시간 제한은 플러그인이 본다. */
    @Test
    void theLibrarianTakesTheTwoPiecesInTheConversation() {
        YamlConfiguration pack = TestSupport.betonQuestPackage();
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        ConfigurationSection buttons = TestSupport.yaml(TestSupport.betonQuest("conversations/festival_librarian.yml").toPath())
                .getConfigurationSection("conversations.festival_librarian.player_options");
        Map<String, SchoolQuests.Offer> offers = offers(quests());
        for (String legend : TestSupport.plugin("festival.yml").getStringList("legendary")) {
            String make = "command 축제의뢰 %player% festival_librarian " + legend;
            List<String> gives = buttons.getKeys(false).stream()
                    .filter(b -> make.equals(pack.getString("actions." + buttons.getString(b + ".actions", "-"))))
                    .filter(b -> buttons.getString(b + ".text").contains("건넨다")).toList();
            assertEquals(1, gives.size(), legend);
            String has = pack.getString("conditions." + buttons.getString(gives.getFirst() + ".conditions"));
            Set<String> pieces = new TreeSet<>();
            for (String part : has.substring("item ".length()).split(",")) {
                String item = pack.getString("items." + part.substring(0, part.indexOf(':')));
                pieces.add(items.getKeys(false).stream()
                        .filter(k -> item.contains("\"name:" + betonQuestName(items.getString(k + ".name")) + "\"")
                                && item.split("\\s+")[1].equals(items.getString(k + ".material")))
                        .findFirst().orElseThrow(() -> new AssertionError("items.yml 에 없는 아이템: " + item)));
            }
            assertEquals(offers.get(legend).cost().keySet(), pieces, legend);
        }
    }

    /** 대화 의뢰는 /퀘스트 에 이름이 나와야 진행 상황을 볼 수 있다. */
    @Test
    void questsThatRunInConversationsHaveANameInTheQuestList() {
        ConfigurationSection objectives = TestSupport.betonQuestPackage().getConfigurationSection("objectives");
        ConfigurationSection names = TestSupport.plugin("config.yml").getConfigurationSection("quests");
        for (String id : objectives.getKeys(false))
            if (!id.startsWith("find_")) assertTrue(names.contains(id), "config.yml 의 quests 에 " + id + " 가 없습니다");
    }

    /** items.yml 의 "&e이름" 을 BetonQuest 가 같은 이름으로 알아보는 꼴로. 서버가 이름에 붙이는 꾸밈 해제까지 적어야 한다 */
    private static String betonQuestName(String name) {
        return name.substring(0, 2) + "<!b><!i><!u><!st><!obf>" + name.substring(2);
    }

    /** 의뢰의 진행은 BetonQuest 에 남으므로 새 경기에서 지울 것이 main.yml 의 new_round 에 모두 있어야 한다. */
    @Test
    void aNewRoundForgetsQuestsThatRunInConversations() {
        ConfigurationSection actions = TestSupport.betonQuestPackage().getConfigurationSection("actions");
        Set<String> reset = new TreeSet<>();
        Deque<String> todo = new ArrayDeque<>(List.of("new_round"));
        while (!todo.isEmpty()) {
            String action = actions.getString(todo.pop());
            assertNotNull(action);
            if (action.startsWith("folder ")) todo.addAll(List.of(action.split("\\s+")[1].split(",")));
            else reset.add(action);
        }
        assertTrue(reset.containsAll(Set.of(
                "objective delete ramen_quest", "point ramen_progress 0 action:set", "tag delete ramen_helped")), reset.toString());

        // 한 경기에 받는 개수를 세는 표시와 점수도 빠짐없이 지운다
        Set<String> cleared = new HashSet<>();
        for (String action : reset) {
            String[] words = action.split("\\s+");
            if (action.startsWith("tag delete ")) for (String tag : words[2].split(",")) cleared.add("tag " + tag);
            if (action.startsWith("point ") && action.endsWith(" 0 action:set")) cleared.add("point " + words[1]);
        }
        Set<String> kept = new TreeSet<>();
        for (String id : actions.getKeys(false)) {
            String[] words = actions.getString(id, "").split("\\s+");
            if (words[0].equals("tag") && words[1].equals("add") && !words[2].startsWith("met_")) kept.add("tag " + words[2]);
            if (words[0].equals("point")) kept.add("point " + words[1]);
        }
        kept.removeAll(cleared);
        assertTrue(kept.isEmpty(), "새 경기에도 남는 기록: " + kept);
    }

    /** 의뢰 창 밖에서 주는 일반 아이템. 모두 받을 길이 있고, 동아리 전용 NPC가 막지 않아야 한다. */
    @Test
    void generalItemsHaveTheSourcesThePlannersChose() {
        YamlConfiguration pack = TestSupport.betonQuestPackage();
        ConfigurationSection actions = pack.getConfigurationSection("actions");
        Set<String> given = new TreeSet<>();
        for (String id : actions.getKeys(false)) {
            String action = actions.getString(id, "");
            if (action.startsWith("command 아이템지급 %player% ")) given.add(action.substring(action.lastIndexOf(' ') + 1));
        }
        assertTrue(ITEMS.containsAll(given), given.toString());
        assertTrue(given.contains("dirty_labcoat"), given.toString());

        assertEquals(Set.of("kim_gyeongmin"), SchoolQuests.openNpcs(quests(), STATIONS));
        YamlConfiguration typo = quests();
        typo.set("open-npcs", List.of("nobody"));
        assertThrows(IllegalArgumentException.class, () -> SchoolQuests.openNpcs(typo, STATIONS));
    }

    @Test
    void plannerMistakesInTheEconomyAreRejected() {
        YamlConfiguration good = withSpecialResource();
        assertEquals(Map.of("school_ramen", "ramen_student"),
                SchoolQuests.specialResources(good, SchoolQuests.parse(good, ITEMS, STATIONS), ITEMS));
        String[][] broken = {
                {"quests.school_ramen.team", "LOGIC"}, // a special resource for one club only
                {"quests.school_ramen.cost", "hanbi_shard"}, // a special resource made from another
                {"special-resources", "school_ramen"}, // not a list
                {"special-resources", "[unknown_item]"},
                {"quests.school_ramen.limit.per-team", "-2"},
                {"quests.school_ramen.limit.every", "60"},
                {"quests.school_ramen.limit.per-team", "0"}, // a special resource anyone can hoard
        };
        for (String[] b : broken) {
            YamlConfiguration q = withSpecialResource();
            if (b[1].equals("hanbi_shard")) q.set(b[0] + ".hanbi_shard", 1);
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
                    npc: principal
                    team: WIN
                    cost: {RAW_IRON: 4}
                """;
        YamlConfiguration server = new YamlConfiguration();
        server.loadFromString(old);
        server.setDefaults(quests());
        Set<String> oldItems = new HashSet<>(ITEMS);
        oldItems.removeAll(ingredients());
        var parsed = SchoolQuests.parse(server, oldItems, STATIONS);
        assertEquals(Map.of(), SchoolQuests.specialResources(server, parsed, oldItems),
                "기본값의 special-resources 를 빌려 와 서버를 멈추지 않는다");
    }

    @Test
    void mistakesInTheNewQuestKeysAreRejected() {
        Map<String, Object> broken = new LinkedHashMap<>();
        broken.put("quests.hanbi_black.reward", "unknown_item");
        broken.put("quests.hanbi_black.amount", 0);
        broken.put("quests.hanbi_white.amount", 65);
        broken.put("quests.win_can.returns", "BUCKET");
        broken.put("quests.win_can.returns.pail", 1);
        broken.put("quests.hose_shard.giver", "nobody");
        broken.put("quests.tnt_duck.cost", null);
        broken.put("quests.tnt_duck.cost.FEATHER", null); // a club quest for nothing
        broken.put("quests.tnt_duck.cost.FEATHERS", 1);
        broken.put("quests.legend_park.limit.per-match", -1);
        broken.forEach((key, value) -> {
            YamlConfiguration q = quests();
            q.set(key, value);
            assertThrows(IllegalArgumentException.class, () -> SchoolQuests.parse(q, ITEMS, STATIONS), key + " = " + value);
        });
    }

    @Test
    void reasonsAndLimitLinesReadNaturally() {
        var limit = new SchoolSupply.Limit(12, 240, 8, 2);
        var ok = new SchoolSupply.Check(null, 0, 3, 1);
        assertEquals("우리 팀 3/8 · 4분마다 하나 · 나 1/2 · 경기 12분부터", SchoolQuests.limitLine(limit, ok));
        assertEquals("270초마다 하나", SchoolQuests.limitLine(new SchoolSupply.Limit(0, 270, 0, 0), ok));
        assertNull(SchoolQuests.limitLine(SchoolSupply.Limit.NONE, ok));
        var once = new SchoolSupply.Limit(0, 0, 0, 0, 1);
        assertEquals("모든 동아리를 통틀어 1개뿐", SchoolQuests.limitLine(once, ok));
        assertEquals("이미 누군가 얻었습니다. 이 아이템은 단 하나뿐입니다",
                SchoolQuests.reason(new SchoolSupply.Check(SchoolSupply.Block.MATCH_CAP, 0, 0, 0), once));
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
