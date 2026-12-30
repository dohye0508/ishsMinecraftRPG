package kr.ishs.raibit.ishsMinecraftRpg;

import kr.ishs.raibit.ishsMinecraftRpg.festival.*;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthCommand;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthCommandLogFilter;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthListener;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthManager;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.listener.MapBorderCommand;
import kr.ishs.raibit.ishsMinecraftRpg.listener.MapBorderListener;
import kr.ishs.raibit.ishsMinecraftRpg.listener.StatListener;
import kr.ishs.raibit.ishsMinecraftRpg.manage.LiveCommands;
import kr.ishs.raibit.ishsMinecraftRpg.manage.Manage;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcCommand;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcManager;
import kr.ishs.raibit.ishsMinecraftRpg.npc.ClubNpcListener;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcStartupListener;
import kr.ishs.raibit.ishsMinecraftRpg.pack.ItemPacks;
import kr.ishs.raibit.ishsMinecraftRpg.pack.PackServer;
import kr.ishs.raibit.ishsMinecraftRpg.plan.FloorMap;
import kr.ishs.raibit.ishsMinecraftRpg.plan.FloorPlans;
import kr.ishs.raibit.ishsMinecraftRpg.plan.PictureGuide;
import kr.ishs.raibit.ishsMinecraftRpg.plan.WorldBoard;
import kr.ishs.raibit.ishsMinecraftRpg.ranking.RankingBoard;
import kr.ishs.raibit.ishsMinecraftRpg.ranking.RankingCommand;
import kr.ishs.raibit.ishsMinecraftRpg.ranking.RankingConfig;
import kr.ishs.raibit.ishsMinecraftRpg.player.*;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItemListener;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItemCommand;
import kr.ishs.raibit.ishsMinecraftRpg.stat.StatCommand;
import kr.ishs.raibit.ishsMinecraftRpg.stat.StatManager;
import kr.ishs.raibit.ishsMinecraftRpg.task.RpgUpdateTask;
import kr.ishs.raibit.ishsMinecraftRpg.zone.ZoneListener;
import kr.ishs.raibit.ishsMinecraftRpg.zone.Zones;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

public final class IshsMinecraftRpg extends JavaPlugin {

    private AuthManager authManager;
    private AutoCloseable authLogFilter;
    private PlayerManager playerManager;
    private StatManager statManager;
    private RpgListener rpgListener;
    private NpcManager npcManager;
    private RankingBoard rankingBoard;
    private FestivalGame festival;
    private ItemPacks itemPacks;
    private FloorMap floorMap;
    private WorldBoard worldBoard;
    private PictureGuide pictureGuide;
    private LiveCommands liveCommands;
    private Manage manage;

    public FestivalGame festival() { return festival; }

    public ItemPacks itemPacks() { return itemPacks; }

    public PictureGuide pictureGuide() { return pictureGuide; }

    public Manage manage() { return manage; }

    @Override
    public void onEnable() {
        // 데이터 폴더 생성
        if (!getDataFolder().exists()) {
            getDataFolder().mkdirs();
        }

        // config.yml 이 없으면 기본 파일 생성
        saveDefaultConfig();

        // Manager 초기화
        playerManager = PlayerManager.getInstance();
        statManager = new StatManager(this, playerManager);
        authManager = new AuthManager(this);
        authLogFilter = AuthCommandLogFilter.install(authManager::isUnauthenticatedName, getLogger());
        rankingBoard = new RankingBoard(this);

        // 커스텀 아이템 태그 초기화
        CustomItems.init(this);
        // 아이템 그림(리소스팩). 설정을 읽을 때(reloadAll) 함께 만든다
        PackServer packServer = new PackServer(getLogger()); // 아이템 그림과 화면 지도의 리소스팩을 내려준다
        itemPacks = new ItemPacks(this, getFile(), packServer);
        getServer().getPluginManager().registerEvents(itemPacks, this);

        // 처음 들어온 사람에게 보여 주는 그림 안내. 보는 동안의 클릭을 가장 먼저 받아야 해서 다른 리스너보다 앞에 둔다
        pictureGuide = new PictureGuide(this);
        getServer().getPluginManager().registerEvents(pictureGuide, this);

        // 모든 설정 파일 로드 (없는 파일은 기본 파일을 만들어 둔다)
        reloadAll();
        try { festival = new FestivalGame(this); }
        catch (Exception e) { throw new IllegalStateException("축제 설정 또는 저장된 경기 상태를 불러오지 못했습니다.", e); }
        getServer().getPluginManager().registerEvents(festival, this);
        FestivalRules festivalRules = new FestivalRules(festival);
        getServer().getPluginManager().registerEvents(festivalRules, this);
        getServer().getPluginManager().registerEvents(festival.siege, this);
        getServer().getPluginManager().registerEvents(festival.quests, this);
        getServer().getPluginManager().registerEvents(festival.tutorial, this);
        getServer().getPluginManager().registerEvents(new TreasureChests(festival), this);
        Bukkit.getScheduler().runTaskTimer(this, festival.broadcast::frame, 1L, 1L);
        getServer().getPluginManager().registerEvents(new WildSupply(festival), this);
        TravelStar travelStar = new TravelStar(festival);
        getServer().getPluginManager().registerEvents(travelStar, this);
        getServer().getPluginManager().registerEvents(new StarGuard(festival), this);
        Bukkit.getScheduler().runTaskTimer(this, () -> {
            festival.tick();
            festival.siege.refresh();
            festival.broadcast.tick();
            for (Player p : Bukkit.getOnlinePlayers()) {
                if (!festival.auth(p) || pictureGuide.showing(p)) continue;
                travelStar.keep(p);
                festivalRules.returnKeptItems(p);
                festival.tutorial.tick(p);
                if (FestivalGame.isMain(p.getWorld())) FestivalArena.showBoundary(p, festival.settings());
            }
        }, 20L, 20L);

        new QuestTrail(festival).start(); // 받은 의뢰의 NPC 쪽으로 이어지는 빛 점선

        // 동아리 점수는 서버를 껐다 켜도 남는다
        ClubScoreManager.getInstance().load(new File(getDataFolder(), "club-scores.yml"));

        // 서버에 이미 접속 중인 플레이어가 있다면(리로드 등) 로드
        for (Player p : getServer().getOnlinePlayers()) {
            playerManager.loadPlayer(p);
            // 스탯 적용
            statManager.applyStats(p);
        }

        // 이벤트 리스너 등록
        rpgListener = new RpgListener(this);
        getServer().getPluginManager().registerEvents(rpgListener, this);
        getServer().getPluginManager().registerEvents(new AuthListener(this, authManager), this);
        // 베드락/교육용 에디션(floodgate)은 이 플러그인보다 늦게 켜지므로 서버 시작이 끝난 뒤 연결한다
        getServer().getScheduler().runTask(this, () -> BedrockSupport.init(getLogger()));
        MapBorderListener mapBorderListener = new MapBorderListener(authManager, festival);
        getServer().getPluginManager().registerEvents(mapBorderListener, this);
        mapBorderListener.startVisualTask(this); // 플레이어별 가상 월드보더로 직사각형 경계를 파란 벽으로 표시
        ZoneListener zoneListener = new ZoneListener(this); // 맵 경계 다음에 등록해야 한다
        getServer().getPluginManager().registerEvents(zoneListener, this);
        zoneListener.start();
        floorMap = new FloorMap(this, packServer); // 학교 지도 (실 안내도)
        getServer().getPluginManager().registerEvents(floorMap, this);
        floorMap.start();
        worldBoard = new WorldBoard(this); // 스폰 앞 전체 지도 게시판
        worldBoard.refresh(loadYaml("plans.yml").getConfigurationSection("board"), this::openDataFile);
        getServer().getPluginManager().registerEvents(new StatListener(playerManager, statManager), this);
        ClubListener clubs = new ClubListener(this);
        getServer().getPluginManager().registerEvents(clubs, this);
        getServer().getScheduler().runTaskTimer(this, clubs::askEveryone, 40L, 40L);
        getServer().getPluginManager().registerEvents(new kr.ishs.raibit.ishsMinecraftRpg.gui.MenuPick(), this);
        getServer().getPluginManager().registerEvents(new CustomItemListener(this), this);

        // 커맨드 등록
        AuthCommand authCmd = new AuthCommand(this, authManager);
        getCommand("인증").setExecutor(authCmd);
        getCommand("인증정보").setExecutor(authCmd);
        getCommand("인증목록").setExecutor(authCmd);

        getCommand("동아리").setExecutor(clubs);
        getCommand("stat").setExecutor(new StatCommand());
        getCommand("도전과제").setExecutor(new AchievementCommand());
        getCommand("lobby").setExecutor(festival);
        getCommand("거점").setExecutor(festival);
        getCommand("중계").setExecutor(festival.broadcast);
        getCommand("축제").setExecutor(festival);
        getCommand("축제의뢰").setExecutor(festival.quests);
        getCommand("튜토리얼").setExecutor(festival.tutorial);
        getCommand("도움말").setExecutor(new HelpCommand());
        getCommand("퀘스트").setExecutor(new QuestCommand(festival.quests));
        getCommand("아이템지급").setExecutor(new CustomItemCommand());
        getCommand("입장허용").setExecutor(new EntryGateCommand(rpgListener));
        getCommand("엔피씨").setExecutor(new NpcCommand(this));
        getCommand("랭킹판").setExecutor(new RankingCommand(this));
        getCommand("지도").setExecutor(floorMap);
        getCommand("맵경계").setExecutor(new MapBorderCommand(this, mapBorderListener));
        getCommand("동아리점수").setExecutor(new ClubScoreCommand());
        getCommand("안내").setExecutor(pictureGuide);
        getCommand("스탯조정").setExecutor(new PlayerAdjustCommand(this));
        ReloadCommand reload = new ReloadCommand(this, mapBorderListener);
        getCommand("설정리로드").setExecutor(reload);
        manage = new Manage(this, reload); // 서버를 켠 채로 설정을 고치는 /설정 과 관리 포트
        getCommand("설정").setExecutor(manage);
        manage.configure(getConfig().getConfigurationSection("manage"));
        // 다른 플러그인의 명령어와 이름이 겹치는지 알 수 있도록 모두 켜진 뒤에 넣는다
        getServer().getScheduler().runTask(this, () -> {
            liveCommands = new LiveCommands(getLogger());
            liveCommands.load(loadYaml("live-commands.yml"));
        });

        // PlaceholderAPI가 설치되어 있다면 연동
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") != null) {
            new PlaceholderHook(this).register();
        }

        // 반복 태스크
        getServer().getScheduler().runTaskTimer(this, new RpgUpdateTask(this), 20L, 20L);
        statManager.startActionBarTask(); // 액션바 업데이트 태스크 시작

        for (World world : Bukkit.getWorlds()) {
            applyWorldSettings(world);
        }

        // NPC 는 Citizens 가 저장된 NPC 를 모두 불러온 뒤(서버 시작이 끝난 뒤)에 npcs.yml 대로 맞춘다
        npcManager = new NpcManager(this);
        if (getServer().getPluginManager().getPlugin("Citizens") != null) {
            getServer().getPluginManager().registerEvents(new NpcStartupListener(this), this);
            getServer().getPluginManager().registerEvents(new ClubNpcListener(festival.quests), this);
        }

        getLogger().info("ISHSMinecraftRpg 활성화 완료 (동아리 " + ClubConfig.all().size()
                + "개, 아이템 " + CustomItems.getIds().size() + "종, 도전과제 " + AchievementConfig.all().size()
                + "개 로드)");
    }

    public AuthManager getAuthManager() {
        return authManager;
    }

    public StatManager getStatManager() {
        return statManager;
    }

    /**
     * 플러그인 폴더의 YAML 파일을 읽습니다. 파일이 없으면 jar 안의 기본 파일을 먼저 복사합니다.
     * 파일에서 빠진 항목은 jar 안의 기본 파일 값으로 채워지므로, 코드에 기본 숫자를 따로 두지 않아도 됩니다.
     */
    public FileConfiguration loadYaml(String fileName) {
        File file = new File(getDataFolder(), fileName);
        if (!file.exists()) {
            saveResource(fileName, false);
        }
        YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
        try (InputStream in = getResource(fileName)) {
            if (in != null) {
                config.setDefaults(YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)));
            }
        } catch (IOException e) {
            getLogger().warning("[" + fileName + "] 기본값을 읽지 못했습니다: " + e.getMessage());
        }
        return config;
    }

    /** 플러그인 폴더의 파일을 엽니다. 거기에 없으면 jar 안의 기본 파일, 그것도 없으면 null */
    private InputStream openDataFile(String path) throws IOException {
        File file = new File(getDataFolder(), path);
        return file.isFile() ? new java.io.FileInputStream(file) : getResource(path);
    }

    /** config.yml 과 모든 설정 파일(zones, plans, messages, gameplay, clubs, items, achievements, help)을 다시 읽습니다. */
    public void reloadAll() {
        reloadAll(null);
    }

    /**
     * @param changed 고친 파일 하나의 이름. 그 파일과 상관없는 그림(지도, 아이템 그림)은 다시 만들지 않아 서버가 멈칫하지 않는다.
     *                null 이면 그림까지 모두 다시 만든다
     */
    public void reloadAll(String changed) {
        Object packBefore = packSettings();
        reloadConfig();
        boolean packs = changed == null || !java.util.Objects.equals(packBefore, packSettings());
        boolean maps = packs || changed.equals("plans.yml");
        MapConfig.load(getConfig());
        Zones.load(loadYaml("zones.yml"), getLogger());
        if (maps) FloorPlans.load(loadYaml("plans.yml"), this::openDataFile, getLogger());
        BedrockConfig.load(getConfig());
        QuestCommand.loadQuestNames(getConfig());
        reloadContent(packs || changed.equals("items.yml"));
        if (maps) {
            if (floorMap != null) floorMap.reload();
            if (worldBoard != null) worldBoard.refresh(loadYaml("plans.yml").getConfigurationSection("board"), this::openDataFile);
            pictureGuide.refresh(loadYaml("plans.yml").getConfigurationSection("guide"), this::openDataFile);
        }
        if (liveCommands != null) liveCommands.load(loadYaml("live-commands.yml"));
        if (manage != null) manage.configure(getConfig().getConfigurationSection("manage"));
    }

    private Object packSettings() {
        var section = getConfig().getConfigurationSection("resource-pack");
        return section == null ? null : section.getValues(true);
    }

    /** npcs.yml 을 다시 읽어 게임 안 NPC 를 그 내용대로 만들고, 옮기고, 지웁니다. @return 반영된 NPC 수 (Citizens 가 없으면 -1) */
    public int reloadNpcs() {
        NpcConfig.load(loadYaml("npcs.yml"), getLogger());
        return npcManager.sync();
    }

    /** config.yml 을 제외한 설정 파일들을 다시 읽어 반영합니다. */
    private void reloadContent(boolean itemPictures) {
        CustomItems.load(loadYaml("items.yml"), ids -> {
            if (festival != null) festival.reload(ids);
        });
        if (itemPacks != null && itemPictures) itemPacks.reload();
        Messages.load(loadYaml("messages.yml"), getLogger());
        GameplayConfig.load(loadYaml("gameplay.yml"), getLogger());
        ClubConfig.load(loadYaml("clubs.yml"), getLogger());
        AchievementConfig.load(loadYaml("achievements.yml"), getLogger());
        HelpCommand.load(loadYaml("help.yml"));
        reloadRanking();
    }

    /** ranking.yml 을 다시 읽어 월드 랭킹판을 새 설정으로 다시 띄웁니다. */
    public void reloadRanking() {
        RankingConfig.load(loadYaml("ranking.yml"), getLogger());
        rankingBoard.refresh();
    }

    @Override
    public void onDisable() {
        if (manage != null) manage.shutdown();
        if (liveCommands != null) liveCommands.clear();
        if (festival != null) festival.broadcast.stop();
        if (npcManager != null) npcManager.removeModels();
        if (floorMap != null) floorMap.shutdown();
        if (worldBoard != null) worldBoard.remove();
        if (pictureGuide != null) pictureGuide.shutdown();
        rankingBoard.remove();
        playerManager.saveAll();
        if (festival != null) festival.shutdown();
        if (authManager != null) authManager.shutdown();
        if (itemPacks != null) itemPacks.shutdown();
        if (authLogFilter != null) {
            try { authLogFilter.close(); } catch (Exception ignored) {}
            authLogFilter = null;
        }
    }

    /** 월드 설정 적용: 게임 규칙과 날씨, 학교 섬 시각은 gameplay.yml 의 world, 월드 스폰은 config.yml 의 spawn.first */
    public void applyWorldSettings(World world) {
        if (world == null) return;

        boolean overworld = world.getEnvironment() == World.Environment.NORMAL && !FestivalGame.isQuasar(world);
        GameplayConfig.applyWorldRules(world, overworld, getLogger());

        // 바닐라 월드보더(정사각형)는 쓰지 않는다. 직사각형 경계는 MapBorderListener가 처리한다.
        // 주의: 맵 위치(좌표)가 나중에 바뀔 수 있으니 config.yml 의 border, spawn, auth 좌표를 다시 확인할 것
        try {
            if (FestivalGame.isMain(world)) {
                GameplayConfig.applySchoolTime(world, getLogger());
                world.setSpawnLocation(MapConfig.firstSpawnLocation(world));
            }
        } catch (Throwable ignored) {}
    }
}
