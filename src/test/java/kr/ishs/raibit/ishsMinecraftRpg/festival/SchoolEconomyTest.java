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
        assertEquals(1000, settings.health, "전설 아이템의 거점 피해 1000 이 곧 파괴");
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
        assertEquals(Set.of("jo_hanbi", "jeong_taeung", "jeon_songhyeon"), SchoolQuests.merchants(quests(), offers));
        List<String> pieces = List.of("songhyeon_shard", "hanbi_shard", "taeung_shard");
        assertEquals("win_blackhole", SchoolQuests.craftOf(offers, pieces).result());
        assertNull(SchoolQuests.craftOf(offers, List.of("hanbi_shard", "hanbi_shard", "taeung_shard")));
        assertNull(SchoolQuests.craftOf(offers, List.of("hanbi_shard", "taeung_shard")));
        // Ordinary echo shards have no item ID.
        assertNull(SchoolQuests.craftOf(offers, Arrays.asList(null, null, null)));
        for (String npc : List.of("jo_hanbi", "jeong_taeung", "jeon_songhyeon"))
            assertEquals("WIN", SchoolQuests.clubOf(offers, npc));
    }

    /** 경기가 없을 때 조한비·정태웅·전송현이 거래 창을 열지 않던 문제. */
    @Test
    void merchantsTradeOutsideARoundButNotWithSomeoneLeftOutOfIt() {
        assertTrue(SchoolQuests.merchantOpen(false, false), "경기 전후에도 거래할 수 있어야 한다");
        assertTrue(SchoolQuests.merchantOpen(true, true));
        assertFalse(SchoolQuests.merchantOpen(false, true), "진행 중인 경기의 비참가자·탈락자는 거래할 수 없다");
    }

    @Test
    void merchantsAndCraftsRejectWhatTheirWindowsCannotShow() {
        YamlConfiguration limited = quests();
        limited.set("quests.hanbi_white.limit.per-team", 3);
        assertThrows(IllegalArgumentException.class,
                () -> SchoolQuests.merchants(limited, SchoolQuests.parse(limited, ITEMS, STATIONS)));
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
        // Two club teachers also have something for everyone, so everyone may start the conversation.
        Set<String> open = Set.of("kim_gyeongmin", "kim_ilgyu");
        for (String teacher : open) {
            assertNull(SchoolQuests.clubOf(offers, teacher), teacher);
            assertTrue(SchoolQuests.visible(offers, teacher, "WIN", true).isEmpty(), teacher + " 의 동아리 의뢰는 부원만 본다");
        }
        for (SchoolQuests.Offer o : offers)
            if (!o.station().isEmpty() && !open.contains(o.station()))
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
            assertTrue(combine.limit().opensAtMinute() > 0, legend + " 는 후반에 열린다");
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
        YamlConfiguration main = TestSupport.yaml(TestSupport.betonQuest("main.yml").toPath());
        ConfigurationSection actions = main.getConfigurationSection("actions");
        ConfigurationSection npcs = TestSupport.plugin("npcs.yml").getConfigurationSection("npcs");
        Set<String> stations = new TreeSet<>();
        offers(quests()).values().stream().filter(o -> !o.talk())
                .forEach(o -> stations.addAll(List.of(o.station(), o.giver())));
        stations.remove("");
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
        }
    }

    /** Buttons reachable from {@code line} without pressing one of {@code without}. */
    private static Set<String> reachable(ConfigurationSection talk, String line, Set<String> without) {
        Set<String> buttons = new TreeSet<>(), lines = new HashSet<>();
        Deque<String> next = new ArrayDeque<>(List.of(line));
        while (!next.isEmpty()) {
            String at = next.pop();
            if (!lines.add(at)) continue;
            for (String button : talk.getString("NPC_options." + at + ".pointers", "").split(","))
                if (!button.isEmpty() && !without.contains(button) && buttons.add(button))
                    for (String to : talk.getString("player_options." + button + ".pointers", "").split(","))
                        if (!to.isEmpty()) next.push(to);
        }
        return buttons;
    }

    private static ConfigurationSection conversation(String npc) {
        return TestSupport.yaml(TestSupport.betonQuest("conversations/" + npc + ".yml").toPath())
                .getConfigurationSection("conversations." + npc);
    }

    @Test
    void everyTalkRewardIsGivenByItsNpcsConversation() {
        ConfigurationSection actions = TestSupport.yaml(TestSupport.betonQuest("main.yml").toPath()).getConfigurationSection("actions");
        offers(quests()).values().stream().filter(SchoolQuests.Offer::talk).forEach(o -> {
            String action = "talk_" + o.id();
            assertEquals("command 축제의뢰 %player% " + o.station() + " " + o.id(), actions.getString(action), action);
            ConfigurationSection talk = conversation(o.station());
            assertTrue(reachable(talk, "start", Set.of()).stream().anyMatch(
                    b -> action.equals(talk.getString("player_options." + b + ".actions"))), o.station() + " 대화에서 " + action);
        });
    }

    @Test
    void schemaNeedsEveryAnswerRight() {
        ConfigurationSection talk = conversation("kim_gyeongmin");
        for (String answer : List.of("a1_right", "a2_right", "a3_right"))
            for (String start : List.of("start", "trade"))
                assertFalse(reachable(talk, start, Set.of(answer)).contains("quiz_take"), answer + " 없이 스키마를 받는다");
    }

    @Test
    void mistakesInSchoolSpotsAndTalkRewardsAreRejected() {
        Map<String, Object> broken = new LinkedHashMap<>();
        broken.put("quests.dumbbell_2kg.place", null);
        broken.put("quests.dumbbell_2kg.talk", true);
        broken.put("quests.ai_glasses.blocks", List.of());
        broken.put("quests.dumbbell_2kg.blocks", List.of(List.of(1, 2)));
        broken.put("quests.dumbbell_2kg.npc", "principal");
        broken.put("quests.dumbbell_2kg.limit", null); // free without end
        broken.put("quests.schema.limit", null);
        broken.put("quests.schema.talk", "yes");
        broken.put("quests.festival_tea.after", "nobody");
        broken.put("quests.win_blackhole.after", "win_blackhole");
        broken.put("quests.festival_heart.after", "jasmine_flower"); // only crafting can be learned
        broken.forEach((path, value) -> {
            YamlConfiguration q = quests();
            q.set(path, value);
            assertThrows(IllegalArgumentException.class, () -> SchoolQuests.parse(q, ITEMS, STATIONS), path + " = " + value);
        });
        YamlConfiguration twice = quests();
        twice.set("quests.dumbbell_2kg.blocks", twice.getList("quests.ai_glasses.blocks"));
        FestivalSettings settings = new FestivalSettings(TestSupport.plugin("festival.yml"));
        SchoolQuests.checkLures(SchoolQuests.parse(quests(), ITEMS, STATIONS), settings);
        assertThrows(IllegalArgumentException.class,
                () -> SchoolQuests.checkLures(SchoolQuests.parse(twice, ITEMS, STATIONS), settings));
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
        assertEquals("이미 누군가 얻었습니다. 이 아이템은 한 경기에 단 하나뿐입니다",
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
