package kr.ishs.raibit.ishsMinecraftRpg;

import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * configs/ 의 설정 파일들끼리, 그리고 설정 파일과 코드가 서로 어긋나지 않는지 검사한다.
 * 기획팀이 파일을 고친 뒤에도 이 테스트(./gradlew test)로 연결이 깨지지 않았는지 확인할 수 있다.
 */
class ConfigIntegrityTest {

    /** messages.yml 문구 안의 {자리표시자} 중, 코드가 값을 채워 주는 것들 (키 → 허용 목록). 여기 없는 키는 자리표시자가 없어야 한다. */
    private static final Map<String, Set<String>> PLACEHOLDERS = new HashMap<>();

    static {
        put("level-up.title", "level");
        put("level-up.broadcast", "player", "level");
        put("entry.status", "state");
        put("reward.mining-stat-point", "points");
        put("reward.kill-stat-point", "points");
        put("reward.pvp-win", "points");
        put("club.bonus-lore", "bonuses");
        put("club.bonus-entry", "stat", "amount");
        put("club.current", "club");
        put("club.left", "club");
        put("club.joined", "club");
        put("stat.gui-player", "player");
        put("stat.gui-stat", "label", "value");
        put("stat.gui-hint", "click", "shift");
        put("stat.gui-info", "level", "exp", "exp-required", "points");
        put("stat.actionbar", "hp", "max-hp");
        put("stat.actionbar-cooldown", "seconds");
        put("quest.entry", "name", "left");
        put("item.id-list", "ids");
        put("zone.blocked", "zone");
        put("floor-map.resized", "size");
        put("floor-map.intro-screen", "key", "sizes");
        put("floor-map.intro", "key");
        put("floor-map.turned-on-screen", "sizes");
        put("floor-map.turned-off", "key");
        put("item.player-not-found", "player");
        put("item.unknown-item", "id");
        put("item.received", "item");
        put("item.given", "player", "item");
        put("reload.auth", "state");
        put("reload.border", "state");
        put("reload.border-range", "min-x", "max-x", "min-z", "max-z");
        put("reload.spawn", "x", "y", "z");
        put("reload.content", "items", "achievements", "clubs");
        put("reload.npc", "count");
        put("npc.list-header", "count");
        put("npc.list-line", "key", "name", "x", "y", "z", "conversation");
        put("npc.bad-key", "key");
        put("npc.already-exists", "key");
        put("npc.unknown-key", "key");
        put("npc.moved", "key");
        put("npc.removed", "key");
        put("npc.write-failed", "error");
        put("npc.added", "key", "name");
        put("scoreboard.lines", "level", "player", "exp", "exp-required", "str", "dex", "int", "hp", "wis",
                "club", "exp-percent", "exp-bar");
        put("scoreboard.section-open", "title");
        put("scoreboard.section-closed", "title");
        put("scoreboard.quest-name", "name", "wait");
        put("scoreboard.quest-wait", "time");
        put("scoreboard.quest-gather", "items");
        put("scoreboard.quest-visit", "npc");
        put("scoreboard.quest-visit-many", "npc", "count");
        put("scoreboard.quest-more", "count");
        put("ranking-board.installed", "x", "y", "z");
        put("club-score.list-line", "club", "score");
        put("map-border.status", "state");
        put("map-border.range", "min-x", "max-x", "min-z", "max-z");
        put("admin.usage", "fields");
        put("admin.player-not-found", "player");
        put("admin.unknown-field", "field", "fields");
        put("admin.bad-number", "value");
        put("admin.out-of-range", "field", "range");
        put("admin.changed", "player", "field", "old", "new");
        put("admin.club-changed", "player", "club");
        put("admin.reset", "player");
        put("admin.info-header", "player");
        put("admin.info-basic", "level", "exp", "exp-required", "points", "club");
        put("admin.info-stats", "stats");
        put("club-score.unknown-club", "club", "clubs");
        put("club-score.bad-number", "value");
        put("club-score.changed", "club", "score");
        put("ranking-board.write-failed", "error");
        put("tab.header", "online");
        put("tab.footer", "online");
        put("auth.list-ok", "player", "info");
        put("auth.list-fail", "player");
        put("auth.list-footer", "count", "total");
        put("auth.list-info-student", "name", "id");
        put("auth.list-info-teacher", "name");
        put("auth.info-student", "player", "name", "id", "generation");
        put("auth.info-teacher", "player", "name");
        put("auth.success-student", "name", "id", "generation");
        put("auth.success-teacher", "name");
        put("auth.join-student", "player", "name", "id");
        put("auth.join-teacher", "player", "name");
        put("auth.quit-student", "player", "name", "id");
        put("auth.quit-teacher", "player", "name");
        put("auth.failed-retry", "remaining");
    }

    private static void put(String key, String... placeholders) {
        PLACEHOLDERS.put(key, new HashSet<>(Arrays.asList(placeholders)));
    }

    // ===== 공통 =====

    @Test
    void everyYamlFileUnderConfigsParses() throws IOException {
        List<Path> yamls;
        try (Stream<Path> walk = Files.walk(Path.of("configs"))) {
            yamls = walk.filter(p -> p.toString().endsWith(".yml")).collect(Collectors.toList());
        }
        assertTrue(yamls.size() >= 10, "configs 에서 yml 을 충분히 찾지 못했습니다: " + yamls.size());
        for (Path yaml : yamls) {
            assertNotNull(TestSupport.yaml(yaml), yaml.toString());
        }
    }

    /** 설정 파일을 실제 로더로 읽었을 때 경고(잘못된 재료 이름, 겹치는 칸, 빠진 값 등)가 없는지 */
    @Test
    void settingsFilesLoadWithoutWarnings() {
        List<String> warnings = new ArrayList<>();
        java.util.logging.Logger log = java.util.logging.Logger.getLogger("test-integrity-" + System.nanoTime());
        log.setUseParentHandlers(false);
        log.addHandler(new java.util.logging.Handler() {
            @Override public void publish(java.util.logging.LogRecord record) { warnings.add(record.getMessage()); }
            @Override public void flush() {}
            @Override public void close() {}
        });

        kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig.load(TestSupport.plugin("gameplay.yml"), log);
        kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig.load(TestSupport.plugin("clubs.yml"), log);
        AchievementConfig.load(TestSupport.plugin("achievements.yml"), log);
        MapConfig.load(TestSupport.plugin("config.yml"));
        kr.ishs.raibit.ishsMinecraftRpg.zone.Zones.load(TestSupport.plugin("zones.yml"), log);

        assertTrue(warnings.isEmpty(), "설정 파일을 읽는 중 경고: " + warnings);
    }

    // ===== messages.yml =====

    /** messages.yml 의 모든 문구 키(점으로 이어진 경로) */
    private static Set<String> messageKeys(YamlConfiguration messages) {
        Set<String> keys = new TreeSet<>();
        for (String key : messages.getKeys(true)) {
            if (!messages.isConfigurationSection(key)) keys.add(key);
        }
        return keys;
    }

    private static String javaTextExcept(String... excludedFileNames) throws IOException {
        Set<String> excluded = new HashSet<>(Arrays.asList(excludedFileNames));
        StringBuilder all = new StringBuilder();
        for (Path p : TestSupport.javaSources()) {
            if (excluded.contains(p.getFileName().toString())) continue;
            all.append(Files.readString(p, StandardCharsets.UTF_8)).append('\n');
        }
        return all.toString();
    }

    @Test
    void everyMessageKeyUsedInCodeExistsInMessagesYml() throws IOException {
        YamlConfiguration messages = TestSupport.plugin("messages.yml");
        Set<String> keys = messageKeys(messages);
        String prefixes = String.join("|", messages.getKeys(false));

        // MapConfig 는 config.yml 의 auth.* 경로를 읽으므로, 문구 키와 이름이 겹쳐서 검사에서 뺀다
        String code = javaTextExcept("MapConfig.java");
        Matcher m = Pattern.compile("\"((?:" + prefixes + ")\\.[a-z0-9][a-z0-9.\\-]*)\"").matcher(code);

        List<String> missing = new ArrayList<>();
        while (m.find()) {
            if (!keys.contains(m.group(1))) missing.add(m.group(1));
        }
        assertTrue(missing.isEmpty(), "코드가 쓰는데 messages.yml 에 없는 문구 키: " + missing);
    }

    @Test
    void noUnusedMessageKeys() throws IOException {
        YamlConfiguration messages = TestSupport.plugin("messages.yml");
        String code = javaTextExcept("MapConfig.java");

        List<String> unused = new ArrayList<>();
        for (String key : messageKeys(messages)) {
            if (!code.contains("\"" + key + "\"")) unused.add(key);
        }
        assertTrue(unused.isEmpty(), "messages.yml 에는 있지만 코드에서 쓰지 않는 문구(고쳐도 반영되지 않음): " + unused);
    }

    @Test
    void messagePlaceholdersAreOnesTheCodeFills() {
        YamlConfiguration messages = TestSupport.plugin("messages.yml");
        Pattern token = Pattern.compile("\\{([a-z0-9-]+)\\}");

        List<String> problems = new ArrayList<>();
        for (String key : messageKeys(messages)) {
            List<String> lines = messages.isList(key) ? messages.getStringList(key) : List.of(messages.getString(key, ""));
            Set<String> allowed = PLACEHOLDERS.getOrDefault(key, Set.of());
            for (String line : lines) {
                Matcher m = token.matcher(line);
                while (m.find()) {
                    if (!allowed.contains(m.group(1))) {
                        problems.add(key + " 의 {" + m.group(1) + "} (허용: " + allowed + ")");
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(), "코드가 채워 주지 않는 자리표시자: " + problems);
    }

    @Test
    void scoreboardFitsOnScreenAndHasNoRankingLines() {
        List<String> lines = TestSupport.plugin("messages.yml").getStringList("scoreboard.lines");
        // 칸 제목 둘, 빈 줄 하나, 퀘스트 하나(두 줄)와 "외 N개"까지는 늘 들어가야 한다
        assertTrue(lines.size() <= 9, "사이드바는 최대 15줄이라 사용자 정보는 9줄까지 쓸 수 있습니다 (현재 " + lines.size() + "줄)");
        assertTrue(lines.stream().noneMatch(l -> l.contains("club-ranking")),
                "동아리 랭킹은 사이드바가 아니라 ranking.yml 의 랭킹판에서 보여 줍니다");
    }

    // ===== 도전과제 연결 =====

    @Test
    void achievementsReferencedByGameplayExist() {
        YamlConfiguration gameplay = TestSupport.plugin("gameplay.yml");
        Set<String> defined = TestSupport.plugin("achievements.yml").getConfigurationSection("achievements").getKeys(false);

        List<String> referenced = new ArrayList<>();
        for (String path : List.of("rewards.kill.achievement", "rewards.death.achievement",
                "rewards.pvp-win.achievement", "rewards.club-coop.achievement")) {
            referenced.add(gameplay.getString(path, ""));
        }
        for (Map<?, ?> special : gameplay.getMapList("rewards.mining.special")) {
            Object achievement = special.get("achievement");
            if (achievement != null) referenced.add(String.valueOf(achievement));
        }
        ConfigurationSection levels = gameplay.getConfigurationSection("leveling.level-achievements");
        for (String level : levels.getKeys(false)) referenced.add(levels.getString(level));

        for (String id : referenced) {
            if (id.isBlank()) continue;
            assertTrue(defined.contains(id), "gameplay.yml 이 연결한 도전과제 '" + id + "' 가 achievements.yml 에 없습니다");
        }
    }

    // ===== 배치(칸 번호) =====

    @Test
    void guiSlotsFitAndDoNotCollide() {
        YamlConfiguration gameplay = TestSupport.plugin("gameplay.yml");
        int size = gameplay.getInt("stats.gui.size");
        Set<Integer> used = new HashSet<>();
        used.add(gameplay.getInt("stats.gui.info-slot"));
        assertTrue(gameplay.getInt("stats.gui.info-slot") < size, "info-slot 이 GUI 크기를 벗어납니다");

        ConfigurationSection attrs = gameplay.getConfigurationSection("stats.attributes");
        for (String id : attrs.getKeys(false)) {
            int slot = attrs.getInt(id + ".slot");
            assertTrue(slot >= 0 && slot < size, id + " slot " + slot + " 이(가) GUI 크기를 벗어납니다");
            assertTrue(used.add(slot), id + " slot " + slot + " 이(가) 다른 칸과 겹칩니다");
            assertNotNull(Material.matchMaterial(attrs.getString(id + ".material", "")), id + " material");
        }
    }

    // ===== 아이템 효과 =====

    @Test
    void itemEffectsAreStructurallyValid() {
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        Set<String> triggers = Set.of("RIGHT_CLICK", "HIT");
        Set<String> actionTypes = Set.of("HEAL", "POTION", "KNOCKBACK", "LAUNCH");

        for (String id : items.getKeys(false)) {
            ConfigurationSection item = items.getConfigurationSection(id);
            assertNotNull(Material.matchMaterial(item.getString("material", "")), id + " material");
            for (Map<?, ?> effect : item.getMapList("effects")) {
                String trigger = String.valueOf(effect.get("trigger"));
                assertTrue(triggers.contains(trigger), id + " trigger " + trigger);
                if (Boolean.TRUE.equals(effect.get("consume"))) {
                    assertEquals("RIGHT_CLICK", trigger, id + ": consume 은 RIGHT_CLICK 전용");
                }
                Object actions = effect.get("actions");
                if (actions == null && effect.get("message") != null) continue; // 안내 문구만 있는 효과
                assertTrue(actions instanceof List && !((List<?>) actions).isEmpty(), id + " 에 actions 가 없습니다");
                for (Object o : (List<?>) actions) {
                    Map<?, ?> action = (Map<?, ?>) o;
                    String type = String.valueOf(action.get("type"));
                    assertTrue(actionTypes.contains(type), id + " action type " + type);
                    if (type.equals("KNOCKBACK") || type.equals("LAUNCH")) {
                        assertEquals("HIT", trigger, id + ": " + type + " 은 HIT 전용");
                    }
                    if (type.equals("POTION")) {
                        assertNotNull(action.get("potion"), id + " POTION 에 potion 이 없습니다");
                        assertTrue(((Number) action.get("seconds")).doubleValue() > 0, id + " POTION seconds");
                    }
                }
            }
        }
    }

    /** 일반 아이템 표(2026-12-28)의 발동 방식과 기능 */
    @Test
    void generalItemsMatchThePlan() {
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        assertEffects(items, "unknown_reagent", "HIT", "TARGET POISON 1 4", "TARGET BLINDNESS 1 4");
        assertEffects(items, "demerit_card", "HIT", "TARGET WEAKNESS 2 5");
        assertEffects(items, "festival_heart", "HIT", "TARGET WEAKNESS 1 8");
        assertEffects(items, "jasmine_tea", "RIGHT_CLICK", "SELF REGENERATION 2 8");
        assertEffects(items, "schema", "RIGHT_CLICK", "SELF STRENGTH 1 30", "SELF SPEED 1 30");
        assertEffects(items, "vending_drink", "RIGHT_CLICK", "SELF REGENERATION 1 5", "SELF SPEED 1 15");
        assertEffects(items, "ai_glasses", "RIGHT_CLICK", "SELF STRENGTH 2 60");

        java.util.Map.of("wanil_staff", "WOODEN_SWORD", "dumbbell", "STONE_AXE", "hard_rock", "WOODEN_AXE",
                "polished_rock", "STONE_AXE").forEach((id, weapon) -> {
            assertEquals(weapon, items.getString(id + ".material"), id);
            assertTrue(items.getBoolean(id + ".unbreakable"), id);
        });
        Map<?, ?> flower = items.getMapList("jasmine_flower.effects").get(0);
        assertFalse(flower.containsKey("actions") || Boolean.TRUE.equals(flower.get("consume")), "자스민 꽃은 재료라 안내만 한다");
        for (String removed : List.of("changbong_spear", "changbong_rod")) assertFalse(items.contains(removed), removed);
    }

    /** 효과가 하나이고 포션이 "대상 포션 단계 초" 목록과 같은지. 우클릭은 소모품, 적중은 대기시간이 있어야 한다 */
    private static void assertEffects(ConfigurationSection items, String id, String trigger, String... potions) {
        List<Map<?, ?>> effects = items.getMapList(id + ".effects");
        assertEquals(1, effects.size(), id);
        Map<?, ?> effect = effects.get(0);
        assertEquals(trigger, effect.get("trigger"), id);
        if (trigger.equals("HIT")) assertTrue(((Number) effect.get("cooldown")).intValue() > 0, id + " cooldown");
        else assertEquals(true, effect.get("consume"), id + " consume");
        assertEquals(List.of(potions), ((List<?>) effect.get("actions")).stream().map(a -> (Map<?, ?>) a)
                .map(a -> (a.get("target") == null ? "SELF" : a.get("target")) + " " + a.get("potion") + " " + a.get("level") + " " + a.get("seconds"))
                .toList(), id);
    }

    // ===== BetonQuest 패키지 =====

    @Test
    void questNamesInConfigMatchBetonQuestObjectives() {
        Set<String> objectives = TestSupport.betonQuestPackage()
                .getConfigurationSection("objectives").getKeys(false);
        ConfigurationSection quests = TestSupport.plugin("config.yml").getConfigurationSection("quests");

        for (String id : quests.getKeys(false)) {
            assertTrue(objectives.contains(id), "config.yml 의 quests 키 '" + id + "' 가 BetonQuest 의 objectives 에 없습니다");
        }
    }

    @Test
    void betonQuestPackageIsConsistent() {
        YamlConfiguration main = TestSupport.betonQuestPackage();
        Set<String> events = main.getConfigurationSection("actions").getKeys(false);
        ConfigurationSection objectives = main.getConfigurationSection("objectives");
        ConfigurationSection eventDefs = main.getConfigurationSection("actions");
        Set<String> items = main.getConfigurationSection("items").getKeys(false);

        // 목표가 가리키는 완료 이벤트와 craft 대상 아이템
        Pattern eventsRef = Pattern.compile("actions:([A-Za-z0-9_,]+)");
        Pattern craft = Pattern.compile("^craft\\s+(\\S+)");
        for (String id : objectives.getKeys(false)) {
            String instruction = objectives.getString(id);
            Matcher m = eventsRef.matcher(instruction);
            while (m.find()) {
                for (String ref : m.group(1).split(",")) {
                    assertTrue(events.contains(ref), "objective " + id + " 의 완료 이벤트 '" + ref + "' 가 events 에 없습니다");
                }
            }
            Matcher c = craft.matcher(instruction);
            if (c.find()) {
                assertTrue(items.contains(c.group(1)), "objective " + id + " 가 쓰는 아이템 '" + c.group(1) + "' 가 items 에 없습니다");
            }
        }

        // folder 이벤트가 묶는 하위 이벤트
        for (String id : events) {
            String instruction = eventDefs.getString(id, "");
            if (!instruction.startsWith("folder ")) continue;
            for (String ref : instruction.split("\\s+")[1].split(",")) {
                assertTrue(events.contains(ref), "event " + id + " 가 묶는 '" + ref + "' 가 events 에 없습니다");
            }
        }

        // conditions: 로 붙인 조건
        Set<String> conditions = main.getConfigurationSection("conditions").getKeys(false);
        Pattern conditionsRef = Pattern.compile("conditions:(\\S+)");
        for (String id : events) {
            Matcher m = conditionsRef.matcher(eventDefs.getString(id, ""));
            while (m.find()) for (String ref : m.group(1).split(","))
                assertTrue(conditions.contains(ref.replaceFirst("^!", "")), "action " + id + " 의 조건 '" + ref + "' 가 conditions 에 없습니다");
        }
    }

    /** 대화가 가리키는 대사, 선택지, 조건, 액션이 모두 있는지. 하나라도 틀리면 게임에서 그 대화가 열리지 않는다 */
    @Test
    void conversationsOnlyPointToThingsThatExist() {
        YamlConfiguration main = TestSupport.betonQuestPackage();
        Set<String> actions = main.getConfigurationSection("actions").getKeys(false);
        Set<String> conditions = main.getConfigurationSection("conditions").getKeys(false);
        List<String> wrong = new ArrayList<>();
        for (java.io.File file : TestSupport.betonQuest("conversations").listFiles((d, n) -> n.endsWith(".yml"))) {
            ConfigurationSection all = TestSupport.yaml(file.toPath()).getConfigurationSection("conversations");
            for (String name : all.getKeys(false)) {
                ConfigurationSection conv = all.getConfigurationSection(name);
                Set<String> lines = conv.getConfigurationSection("NPC_options").getKeys(false);
                Set<String> buttons = conv.getConfigurationSection("player_options").getKeys(false);
                missing(wrong, name + " first", conv.getString("first"), lines);
                Set<String> used = new HashSet<>();
                for (String side : List.of("NPC_options", "player_options")) {
                    for (String id : conv.getConfigurationSection(side).getKeys(false)) {
                        String at = side + "." + id;
                        boolean npc = side.equals("NPC_options");
                        String pointers = conv.getString(at + ".pointers");
                        missing(wrong, name + " " + id + " pointers", pointers, npc ? buttons : lines);
                        missing(wrong, name + " " + id + " conditions", conv.getString(at + ".conditions"), conditions);
                        missing(wrong, name + " " + id + " actions", conv.getString(at + ".actions"), actions);
                        if (npc && pointers != null) used.addAll(List.of(pointers.split(",")));
                    }
                }
                for (String button : buttons)
                    if (!used.contains(button)) wrong.add(name + " 의 " + button + " 선택지가 어느 대사에도 나오지 않습니다");
            }
        }
        assertTrue(wrong.isEmpty(), String.join("\n", wrong));
    }

    private static void missing(List<String> wrong, String where, String refs, Set<String> known) {
        if (refs == null) return;
        for (String ref : refs.split(",")) {
            if (!known.contains(ref.trim().replaceFirst("^!", ""))) wrong.add(where + " 의 '" + ref + "' 가 없습니다");
        }
    }

    @Test
    void npcsYmlIsValidAndLinkedToConversations() {
        YamlConfiguration cfg = TestSupport.plugin("npcs.yml");
        java.util.Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(cfg, null);

        // 형식이 틀려 건너뛰어지는 항목이 없어야 한다
        ConfigurationSection raw = cfg.getConfigurationSection("npcs");
        Set<String> declared = raw == null ? Set.of() : raw.getKeys(false);
        assertEquals(declared, npcs.keySet(), "npcs.yml 에서 형식이 잘못되어 무시되는 NPC 가 있습니다");

        for (NpcConfig.Npc npc : npcs.values()) {
            assertTrue(!npc.name.isBlank(), npc.key + " name");
            java.io.File file = TestSupport.betonQuest("conversations/" + npc.conversation + ".yml");
            assertTrue(file.exists(), npc.key + " 의 대화 파일이 없습니다: " + file);
            YamlConfiguration conv = TestSupport.yaml(file.toPath());
            assertTrue(conv.isConfigurationSection("conversations." + npc.conversation),
                    file.getName() + " 안에 '" + npc.conversation + "' 대화가 정의되어 있지 않습니다");
        }

        // main.yml 에는 NPC 연결이 없어야 한다 (NPC 연결은 npcs.yml 에서 자동 생성됨)
        YamlConfiguration main = TestSupport.yaml(TestSupport.betonQuest("main.yml").toPath());
        assertTrue(!main.isSet("npcs") && !main.isSet("npc_conversations"),
                "main.yml 에 npcs/npc_conversations 가 있습니다. NPC 는 npcs.yml 에서만 관리합니다");
    }

    // ===== 지혜의 샘 비밀 =====

    /**
     * festival-quests.yml 에서 secret: true 인 의뢰의 보상 아이템 이름과, 의뢰가 모두 비밀인 NPC 의 이름이
     * 누구나 보는 곳(독서대 책, 다른 NPC 대화, 도움말, 문구, 다른 아이템 이름과 설명)에 나오지 않는지
     */
    @Test
    void secretQuestsAreNotNamedInPublicText() throws IOException {
        ConfigurationSection quests = TestSupport.plugin("festival-quests.yml").getConfigurationSection("quests");
        ConfigurationSection items = TestSupport.plugin("items.yml").getConfigurationSection("items");
        Map<String, NpcConfig.Npc> npcs = NpcConfig.parse(TestSupport.plugin("npcs.yml"), null);

        Set<String> secretItems = new HashSet<>();
        Map<String, Boolean> onlySecrets = new HashMap<>();
        for (String id : quests.getKeys(false)) {
            boolean secret = quests.getBoolean(id + ".secret");
            if (secret) secretItems.add(id);
            onlySecrets.merge(quests.getString(id + ".npc"), secret, Boolean::logicalAnd);
        }
        Set<String> words = new TreeSet<>();
        for (String id : secretItems) words.add(plain(items.getString(id + ".name", id)));
        Set<String> ownConversations = new HashSet<>();
        onlySecrets.forEach((station, secret) -> {
            if (!secret) return;
            String name = plain(npcs.get(station).name);
            String person = name.split(" ")[0];
            words.add(name);
            words.add(person);
            // "안지혜 선생님" 은 성을 뺀 "지혜 선생님" 으로도 불린다
            if (person.length() >= 3) words.add(name.substring(1));
            ownConversations.add(npcs.get(station).conversation + ".yml");
        });

        Map<String, String> publicText = new java.util.LinkedHashMap<>();
        publicText.put("festival.yml library-pages",
                String.join("\n", TestSupport.plugin("festival.yml").getStringList("library-pages")));
        for (String file : List.of("help.yml", "messages.yml")) {
            publicText.put(file, Files.readString(Path.of("configs", "ishsMinecraftRpg", file), StandardCharsets.UTF_8));
        }
        for (String id : items.getKeys(false)) {
            if (secretItems.contains(id)) continue;
            publicText.put("items.yml " + id,
                    items.getString(id + ".name", "") + "\n" + String.join("\n", items.getStringList(id + ".lore")));
        }
        for (java.io.File f : TestSupport.betonQuest("conversations").listFiles((d, n) -> n.endsWith(".yml"))) {
            if (!ownConversations.contains(f.getName())) publicText.put(f.getName(), saidWithoutTheSecret(f.toPath()));
        }

        List<String> leaks = new ArrayList<>();
        publicText.forEach((where, text) -> {
            for (String word : words) {
                if (plain(text).contains(word)) leaks.add(where + " → " + word);
            }
        });
        assertTrue(leaks.isEmpty(), "비밀 의뢰(secret: true)의 아이템이나 NPC 이름이 누구나 보는 곳에 적혀 있습니다: " + leaks);
    }

    /** 지혜의 샘 비밀을 모르면 참이 될 수 없는 조건. 비밀 의뢰는 knows_secret 이 있어야만 받을 수 있다. */
    private static final Set<String> SECRET_GATES =
            Set.of("knows_secret", "ahn_on", "ahn_helped", "photo_on", "photo_helped", "legend_has_wisdom");

    @Test
    void secretQuestsCanOnlyBeAcceptedWithTheSecret() {
        ConfigurationSection actions = TestSupport.betonQuestPackage().getConfigurationSection("actions");
        for (String accept : List.of("ahn_accept", "photo_accept"))
            assertTrue(actions.getString(accept).contains(",knows_secret"), accept);
    }

    /** 비밀을 모르는 사람이 이 대화에서 볼 수 있는 대사와 선택지 */
    private static String saidWithoutTheSecret(Path file) {
        ConfigurationSection all = TestSupport.yaml(file).getConfigurationSection("conversations");
        StringBuilder said = new StringBuilder();
        for (String key : all.getKeys(false)) {
            ConfigurationSection conv = all.getConfigurationSection(key);
            java.util.Deque<String> todo = new java.util.ArrayDeque<>();
            for (String line : conv.getString("first", "").split(",")) todo.add("NPC_options." + line.trim());
            Set<String> seen = new HashSet<>();
            while (!todo.isEmpty()) {
                String at = todo.pop();
                List<String> needs = List.of(conv.getString(at + ".conditions", "").split(","));
                if (!conv.contains(at) || !java.util.Collections.disjoint(needs, SECRET_GATES) || !seen.add(at)) continue;
                said.append(conv.getString(at + ".text", "")).append('\n');
                String next = at.startsWith("NPC_options.") ? "player_options." : "NPC_options.";
                for (String to : conv.getString(at + ".pointers", "").split(",")) todo.add(next + to.trim());
            }
            assertFalse(seen.isEmpty(), file + " 에서 아무 말도 하지 않습니다");
        }
        return said.toString();
    }

    private static String plain(String text) {
        return text.replaceAll("[&§][0-9a-fk-orA-FK-OR]", "");
    }

    @Test
    void conversationFilesAreAllUsedByAnNpc() {
        java.util.Set<String> used = new HashSet<>();
        for (NpcConfig.Npc npc : NpcConfig.parse(TestSupport.plugin("npcs.yml"), null).values()) used.add(npc.conversation);
        java.io.File[] files = TestSupport.betonQuest("conversations").listFiles((d, n) -> n.endsWith(".yml"));
        for (java.io.File f : files) {
            String name = f.getName().replace(".yml", "");
            assertTrue(used.contains(name), "대화 파일 " + f.getName() + " 을 쓰는 NPC 가 npcs.yml 에 없습니다");
        }
    }
}
