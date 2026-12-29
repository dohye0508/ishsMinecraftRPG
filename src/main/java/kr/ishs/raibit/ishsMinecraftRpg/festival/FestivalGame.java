package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.player.ClubGUI;
import kr.ishs.raibit.ishsMinecraftRpg.player.ClubScoreManager;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.FireworkMeta;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.scheduler.BukkitTask;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.*;

public final class FestivalGame implements CommandExecutor, Listener {
    /** Where the travel menu, /학교 and /거점 lead. */
    enum Trip {
        SCHOOL("학교에 도착했습니다."),
        BASE("자기 동아리 거점에 도착했습니다."),
        WILD("백운산에 도착했습니다. 적팀과 교전할 수 있습니다. 돌아갈 때는 이동의 별이나 /학교, /거점");

        final String arrival;

        Trip(String arrival) {
            this.arrival = arrival;
        }
    }

    final IshsMinecraftRpg plugin;
    public final FestivalMatch match;
    public final FestivalBroadcast broadcast;
    public final SchoolQuests quests;
    /** Per-round limits of school quests: special resources, cooldowns and gates. */
    public final SchoolSupply supply;
    public final FestivalSiege siege;
    public final FestivalTutorial tutorial;
    private FestivalSettings settings;
    private World wild;
    private Location wildSpawn;
    private final NamespacedKey lastCombat;
    private final NamespacedKey hintBook;
    /** Marks the ceremony's fireworks so their bursts don't hurt anyone. */
    private final NamespacedKey ceremony;
    private final Map<UUID, BukkitTask> recalls = new HashMap<>();
    /** Seconds left at the previous tick, so each countdown warning shows once; -1 when unknown. */
    private int lastSecondsLeft = -1;
    /** The bridge cleanup started by the last reset, if it is still going. */
    private BukkitTask sweep;
    /** The /축제 바다 job, while it is still going. */
    private BukkitTask seaJob;
    /** The last pacing estimate of the loaded settings, worked out off the main thread; null until ready. */
    private volatile PacingModel.Report pacing;
    /** Why the pacing estimate could not be made, or null. */
    private volatile String pacingError;
    /** Counts reloads, so an estimate of older settings never replaces a newer one. */
    private int pacingGeneration;
    /** Seconds before the end at which everyone is warned. The last ten also get a title. */
    private static final int[] WARNINGS = {600, 300, 60, 30, 10, 9, 8, 7, 6, 5, 4, 3, 2, 1};
    private static final Map<String, Color> FIREWORK =
            Map.of(
                    "WIN", Color.RED,
                    "QUASAR", Color.PURPLE,
                    "TNT", Color.YELLOW,
                    "PLUTONIUM", Color.SILVER,
                    "LOGIC", Color.AQUA,
                    "LOTTOL", Color.LIME);

    public FestivalGame(IshsMinecraftRpg plugin) throws Exception {
        this.plugin = plugin;
        match = new FestivalMatch(plugin.getDataFolder().toPath().resolve("state/festival.yml"));
        match.load();
        broadcast = new FestivalBroadcast(this);
        lastCombat = new NamespacedKey(plugin, "festival_combat_until");
        hintBook = new NamespacedKey(plugin, "festival_library_book");
        ceremony = new NamespacedKey(plugin, "festival_ceremony");
        supply = new SchoolSupply(plugin.getDataFolder().toPath().resolve("state/school-supply.yml"));
        try {
            supply.load();
            supply.follow(match.round(), match.running(), System.currentTimeMillis());
        } catch (Exception e) {
            // Limits still work from memory; they just won't survive the next restart.
            plugin.getLogger().warning("학교 의뢰 기록(state/school-supply.yml)을 읽거나 저장하지 못했습니다: " + e.getMessage());
        }
        quests = new SchoolQuests(this);
        reload();
        match.rememberMaxHealth(settings.health);
        match.rememberStart(System.currentTimeMillis());
        siege = new FestivalSiege(this);
        tutorial = new FestivalTutorial(this);
        match.enableAsyncSaves(plugin.getLogger());
        supply.enableAsyncSaves(plugin.getLogger());
    }

    public void shutdown() {
        quests.clearScenes();
        siege.shutdown();
        match.flushAndClose();
        supply.flushAndClose();
    }

    public void reload() {
        reload(Set.copyOf(CustomItems.getIds()));
    }

    public void reload(Set<String> itemIds) {
        var config = plugin.loadYaml("festival.yml");
        if (match.running()
                && FestivalSettings.useSavedLayout(config, match.layout(), settings != null))
            plugin.getLogger().warning("진행 중인 경기의 원래 야생 월드와 전장 좌표를 저장 기록에서 복구했습니다.");
        FestivalSettings next = new FestivalSettings(config);
        if (settings != null
                && (!settings.wildKey.equals(next.wildKey)
                        || (match.running() && !settings.layout.equals(next.layout))))
            throw new IllegalArgumentException("진행 중인 경기의 지형 또는 사용 중인 야생 월드 키가 바뀌었습니다");
        for (Material material : next.repairCost.keySet())
            if (!material.isItem() || material.isAir())
                throw new IllegalArgumentException("repair.cost 에는 가방에 넣을 수 있는 아이템만 쓸 수 있습니다: " + material);
        if (next.librarySecret != null) {
            String key = next.librarySecret.item();
            Material material = Material.getMaterial(key);
            if (material == null ? !itemIds.contains(key) : !material.isItem() || material.isAir())
                throw new IllegalArgumentException(
                        "library-secret.item 은 손에 들 수 있는 일반 아이템이나 items.yml 의 아이템 ID여야 합니다: " + key);
        }
        next.checkTreasure();
        Set<String> missing = new TreeSet<>(next.weapons.keySet());
        missing.addAll(next.legendary);
        missing.removeAll(itemIds);
        if (!missing.isEmpty())
            throw new IllegalArgumentException("items.yml에서 거점 아이템을 확인하세요: " + missing);
        var stations = plugin.loadYaml("npcs.yml").getConfigurationSection("npcs");
        if (stations == null) throw new IllegalArgumentException("npcs.yml의 npcs 항목을 확인하세요");
        var questConfig = plugin.loadYaml("festival-quests.yml");
        quests.load(questConfig, itemIds, stations.getKeys(false), next);
        settings = next;
        checkPacing(questConfig.getConfigurationSection("pacing"));
        if (wild != null) FestivalArena.refreshLibrary(mainWorld(), settings, hintBook);
    }

    /**
     * Estimates the round's pace with the loaded costs and limits, off the main thread, and warns in
     * the console about items nobody can make. Planners see the full table with /축제 속도.
     */
    private void checkPacing(org.bukkit.configuration.ConfigurationSection config) {
        int generation = ++pacingGeneration;
        pacing = null;
        pacingError = null;
        PacingModel model;
        try {
            model = PacingModel.of(quests.recipes(), settings, config);
        } catch (IllegalArgumentException e) {
            pacingError = e.getMessage();
            plugin.getLogger().warning("[경기 속도] 계산할 수 없습니다: " + e.getMessage());
            return;
        }
        Bukkit.getScheduler()
                .runTaskAsynchronously(
                        plugin,
                        () -> {
                            PacingModel.Report report = model.report();
                            Bukkit.getScheduler().runTask(plugin, () -> {
                                if (generation != pacingGeneration) return; // settings changed meanwhile
                                pacing = report;
                                for (String problem : PacingModel.problems(report))
                                    plugin.getLogger().warning("[경기 속도] " + problem + "  (/축제 속도 로 전체 표 확인)");
                            });
                        });
    }

    private void showPacing(CommandSender sender) {
        if (pacingError != null) {
            sender.sendMessage("경기 속도를 계산할 수 없습니다: " + pacingError);
            return;
        }
        PacingModel.Report r = pacing;
        if (r == null) {
            sender.sendMessage("경기 속도를 계산하는 중입니다. 잠시 뒤 다시 입력하세요.");
            return;
        }
        sender.sendMessage(Component.text("━━ 경기 속도 예상 (가장 빠른 경우, festival-quests.yml 의 pacing 가정) ━━", NamedTextColor.GOLD));
        sender.sendMessage(Component.text("동아리   첫 특수 아이템(보통/손발 맞는 팀) · 거점 정복 가능(손발 맞는/보통 팀, 운 최고)", NamedTextColor.GRAY));
        for (String team : r.firstSpecialTypical().keySet())
            sender.sendMessage(team + "  " + PacingModel.clock(r.firstSpecialTypical().get(team)) + " / "
                    + PacingModel.clock(r.firstSpecialCoordinated().get(team)) + " · "
                    + PacingModel.clock(r.conquestCoordinated().get(team)) + " / "
                    + PacingModel.clock(r.conquestTypical().get(team)) + ", "
                    + PacingModel.clock(r.conquestLucky().get(team)));
        r.legendCoordinated().forEach((id, t) -> sender.sendMessage(
                "전설 " + id + "  최초 " + PacingModel.clock(t)));
        List<String> problems = PacingModel.problems(r);
        if (problems.isEmpty()) sender.sendMessage(Component.text("모든 아이템을 만들 수 있습니다.", NamedTextColor.GREEN));
        else problems.forEach(line -> sender.sendMessage(Component.text("확인 필요: " + line, NamedTextColor.RED)));
    }

    public FestivalSettings settings() {
        return settings;
    }

    private static final NamespacedKey OVERWORLD_KEY = NamespacedKey.minecraft("overworld");

    public static World mainWorld() {
        return Bukkit.getWorld(OVERWORLD_KEY);
    }

    public static boolean isMain(World w) {
        return w != null && w.getKey().equals(OVERWORLD_KEY);
    }

    /** quasar-world 플러그인이 만드는 우주. 시간과 화면 안내(액션바)를 그 플러그인이 맡는다. 설치하지 않으면 없는 월드다. */
    public static boolean isQuasar(World w) {
        return w != null && w.getKey().getNamespace().equals("quasarworld");
    }

    public boolean isWild(World w) {
        return w != null && w.getKey().equals(settings.wildKey);
    }

    /** The school map or the wild: the worlds where the festival's PvP rules apply. */
    public boolean field(World w) {
        return isMain(w) || isWild(w);
    }

    public boolean atSchool(Location loc) {
        return isMain(loc.getWorld()) && settings.school.contains(loc);
    }

    public boolean auth(Player p) {
        return plugin.getAuthManager().isAuthenticated(p);
    }

    public boolean playing(Player p) {
        return auth(p) && match.playing(p.getUniqueId()) && p.getGameMode() != GameMode.SPECTATOR;
    }

    public static String club(Player p) {
        PlayerData data = PlayerManager.getInstance().getPlayerData(p);
        return data == null ? null : data.getClub();
    }

    @EventHandler
    public void serverLoaded(ServerLoadEvent event) {
        Bukkit.getScheduler().runTask(plugin, this::loadWorld);
    }

    private void expandSavedBorder() {
        // Imported maps can retain a damaging vanilla border in addition to our rectangular player
        // border.
        WorldBorder border = mainWorld().getWorldBorder();
        Location center = border.getCenter();
        var area = settings.arena;
        double half =
                Math.max(
                        Math.max(center.getX() - area.minX(), area.maxX() + 1 - center.getX()),
                        Math.max(center.getZ() - area.minZ(), area.maxZ() + 1 - center.getZ()));
        double minimum = 2 * (half + 2);
        if (border.getSize() < minimum) border.setSize(minimum);
    }

    public void loadWorld() {
        if (mainWorld() == null) throw new IllegalStateException("학교 월드를 아직 불러오지 못했습니다");
        if (match.running() && match.layout().isEmpty()) {
            if (FestivalArena.ready(mainWorld(), settings)) match.rememberLayout(settings.layout);
            else plugin.getLogger().warning("기존 경기의 원래 포털과 여섯 거점을 확인해야 좌표를 기록할 수 있습니다.");
        }
        if (match.phase() != FestivalMatch.Phase.WAITING) {
            expandSavedBorder();
            FestivalArena.refreshLibrary(mainWorld(), settings, hintBook);
        }
        // A round that finished while the server went down still gets its ceremony and points.
        announceWinner();
        // Without its map files the server would quietly generate a random world under this key.
        Path files = Bukkit.getWorldContainer().toPath().resolve(mainWorld().getName())
                .resolve(Path.of("dimensions", settings.wildKey.getNamespace(), settings.wildKey.getKey()));
        if (!Files.isDirectory(files.resolve("region")))
            plugin.getLogger().warning("야생 맵 파일이 없어 새 지형을 만듭니다. 서버를 끄고 맵 폴더를 넣어 주세요: " + files);
        wild =
                WorldCreator.ofKey(settings.wildKey)
                        .environment(World.Environment.NORMAL)
                        .type(WorldType.NORMAL)
                        .createWorld();
        if (wild == null) throw new IllegalStateException("야생 월드 생성 실패");
        Location spawn = wild.getSpawnLocation();
        for (int r = 0; r <= 32; r++) {
            for (int dx = -r; dx <= r; dx++)
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    Block ground =
                            wild.getHighestBlockAt(
                                    spawn.getBlockX() + dx,
                                    spawn.getBlockZ() + dz,
                                    HeightMap.MOTION_BLOCKING_NO_LEAVES);
                    if (!ground.getType().isSolid()
                            || Set.of(Material.MAGMA_BLOCK, Material.CACTUS, Material.CAMPFIRE)
                                    .contains(ground.getType())) continue;
                    Block feet = ground.getRelative(0, 1, 0);
                    if (feet.isPassable()
                            && !feet.isLiquid()
                            && feet.getRelative(0, 1, 0).isPassable()) {
                        wildSpawn = feet.getLocation().add(.5, 0, .5);
                        plugin.getLogger().info("축제 야생 준비 완료 " + wild.getKey());
                        // Nobody has to start the game by hand: it is open whenever the server is.
                        if (match.phase() == FestivalMatch.Phase.WAITING) begin(Bukkit.getConsoleSender());
                        return;
                    }
                }
        }
        plugin.getLogger().warning("야생 스폰 주변에 안전한 땅이 없습니다. 야생 스폰을 지정한 뒤 다시 시작하세요.");
    }

    public void afterAuth(Player player) {
        broadcast.afterAuth(player);
        UUID id = player.getUniqueId();
        if (match.takeWipe(id)) clearForNewRound(player);
        long pendingCombat = match.combatUntil(id);
        if (pendingCombat > System.currentTimeMillis()) markCombat(player, pendingCombat);
        String club = club(player);
        String recorded = match.team(id);
        if (recorded != null && !recorded.equals(club)) {
            PlayerData data = PlayerManager.getInstance().getPlayerData(player);
            if (data != null) {
                data.setClub(recorded);
                PlayerManager.getInstance().savePlayerData(id, data);
                club = recorded;
            }
        }
        if (match.running()
                && club != null
                && FestivalMatch.TEAMS.contains(club)
                && match.team(id) == null) match.enroll(id, club);
        if (match.eliminated(id)
                || (match.running()
                        && club != null
                        && FestivalMatch.TEAMS.contains(club)
                        && !match.playing(id))) {
            player.setGameMode(GameMode.SPECTATOR);
            player.sendMessage("거점과 마지막 목숨을 잃은 동아리는 관전으로 참여합니다.");
        }
    }

    public boolean select(Player p, String team) {
        if (!auth(p) || broadcast.active(p) || !match.joinable(team)) return false;
        return !match.running() || match.enroll(p.getUniqueId(), team);
    }

    public boolean canHarm(Player a, Player b) {
        if (a == b) return true;
        return playing(a) && !atSchool(a.getLocation()) && canHitFromField(a.getUniqueId(), b);
    }

    boolean canHitFromField(UUID attacker, Player victim) {
        return match.playing(attacker)
                && playing(victim)
                && !atSchool(victim.getLocation())
                && !Objects.equals(match.team(attacker), match.team(victim.getUniqueId()));
    }

    void combat(UUID attacker, Player victim) {
        long until = System.currentTimeMillis() + settings.combatSeconds * 1000L;
        Player online = Bukkit.getPlayer(attacker);
        if (online == null) match.recordOfflineCombat(attacker, until);
        else markCombat(online, until);
        markCombat(victim, until);
    }

    private void markCombat(Player p, long until) {
        var data = p.getPersistentDataContainer();
        if (until > data.getOrDefault(lastCombat, PersistentDataType.LONG, 0L))
            data.set(lastCombat, PersistentDataType.LONG, until);
        cancelRecall(p);
    }

    boolean hasActiveRecall(Player player) {
        return !recalls.isEmpty() && recalls.containsKey(player.getUniqueId());
    }

    public void cancelRecall(Player player) {
        BukkitTask task = recalls.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
            player.sendMessage("이동이 취소되었습니다.");
        }
    }

    /** Where {@code trip} ends, or {@code null} when the player cannot go there now. */
    Location destination(Player player, Trip trip) {
        if (trip == Trip.SCHOOL) return MapConfig.firstSpawnLocation(mainWorld());
        if (trip == Trip.WILD) return playing(player) ? wildSpawn : null;
        String team = match.team(player.getUniqueId());
        if (!playing(player) || match.hp(team) == 0) return null;
        return settings.bases.get(team).home().center(mainWorld());
    }

    /** 전투 직후이거나 탈것에 타고 있어서 순간이동할 수 없는 상태. */
    public boolean travelLocked(Player p) {
        long until = p.getPersistentDataContainer().getOrDefault(lastCombat, PersistentDataType.LONG, 0L);
        return until > System.currentTimeMillis() || p.isInsideVehicle();
    }

    void travel(Player p, Trip trip) {
        if (!auth(p)) {
            p.sendMessage("인증 후 이동할 수 있습니다.");
            return;
        }
        if (destination(p, trip) == null) {
            p.sendMessage(trip == Trip.BASE ? "귀환할 수 있는 자기 동아리 거점이 없습니다." : "진행 중인 경기의 참가자가 이용할 수 있습니다.");
            return;
        }
        if (travelLocked(p)) {
            p.sendMessage("전투가 끝나고 탈것에서 내린 뒤 이동하세요.");
            return;
        }
        if (recalls.containsKey(p.getUniqueId())) return;
        p.sendMessage(settings.warmupSeconds + "초간 제자리에 있으면 이동합니다.");
        recalls.put(
                p.getUniqueId(),
                Bukkit.getScheduler()
                        .runTaskLater(
                                plugin,
                                () -> {
                                    recalls.remove(p.getUniqueId());
                                    Location target = destination(p, trip);
                                    if (target != null
                                            && p.isOnline()
                                            && auth(p)
                                            && !p.isDead()
                                            && !p.isInsideVehicle()
                                            && p.teleport(target))
                                        p.sendMessage(trip.arrival);
                                },
                                Math.max(1, settings.warmupSeconds * 20L)));
    }

    public void portal(Player p) {
        if (!playing(p) || wildSpawn == null) {
            p.sendMessage("진행 중인 경기의 참가자가 이용할 수 있습니다.");
            return;
        }
        cancelRecall(p);
        if (p.teleport(wildSpawn)) p.sendMessage(Trip.WILD.arrival);
    }

    public void attack(Player p, String target, ItemStack item) {
        siege.useOnCore(p, target, item);
    }

    /**
     * Once per finished round: club points right away, then, after the last conquest title has
     * shown, the final standings, a winner title and fireworks.
     */
    public void announceWinner() {
        if (match.phase() != FestivalMatch.Phase.FINISHED || match.awarded()) return;
        match.markAwarded();
        List<FestivalMatch.Standing> table = match.standings();
        Map<String, Integer> points = new LinkedHashMap<>();
        for (FestivalMatch.Standing s : table) {
            int earned = points(s);
            points.put(s.team(), earned);
            if (earned > 0 && !ClubScoreManager.getInstance().addScore(s.team(), earned))
                plugin.getLogger().warning("clubs.yml 에 " + s.team() + " 동아리가 없어 축제 점수를 더하지 못했습니다.");
        }
        siege.refresh();
        int round = match.round();
        Bukkit.getScheduler().runTaskLater(plugin, () -> celebrate(round, table, points), 40L);
    }

    private int points(FestivalMatch.Standing s) {
        return s.members() > 0 && s.rank() <= settings.rankPoints.size() ? settings.rankPoints.get(s.rank() - 1) : 0;
    }

    private void celebrate(int round, List<FestivalMatch.Standing> table, Map<String, Integer> points) {
        if (match.round() != round || match.phase() != FestivalMatch.Phase.FINISHED) return;
        Bukkit.broadcast(Component.text("━━━━━━ 곰솔제 최종 순위 ━━━━━━", NamedTextColor.GOLD));
        for (FestivalMatch.Standing s : table) Bukkit.broadcast(standingLine(s, points.getOrDefault(s.team(), 0)));

        List<String> winners = match.winners();
        FestivalMatch.Standing top = table.get(0);
        boolean lastStanding = table.stream().filter(FestivalMatch.Standing::alive).count() == 1;
        Title title =
                Title.title(
                        winners.size() == 1
                                ? Component.text(winners.get(0) + " 우승!", FestivalSiege.TEXT.get(winners.get(0)))
                                : Component.text(String.join(" · ", winners) + " 공동 우승!", NamedTextColor.GOLD),
                        Component.text(
                                lastStanding ? "마지막까지 살아남은 동아리" : describe(top), NamedTextColor.WHITE),
                        Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(6), Duration.ofSeconds(1)));
        for (Player q : Bukkit.getOnlinePlayers()) {
            showContribution(q);
            q.showTitle(title);
            q.playSound(q.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1f);
        }

        // Fireworks over each winning base and around its members, a few waves a second apart.
        Map<Location, Color> spots = new LinkedHashMap<>();
        for (String team : winners) {
            Color color = FIREWORK.getOrDefault(team, Color.WHITE);
            spots.put(settings.bases.get(team).core().center(mainWorld()).add(0, 2, 0), color);
            for (Player q : Bukkit.getOnlinePlayers())
                if (team.equals(match.team(q.getUniqueId())) && spots.size() < 24)
                    spots.put(q.getLocation().add(0, 1, 0), color);
        }
        // A rocket in a chunk nobody is near never bursts, so the sky stays loaded until the last wave is over.
        List<Chunk> sky = spots.keySet().stream().map(Location::getChunk).distinct().toList();
        sky.forEach(siege::hold);
        new BukkitRunnable() {
            int wave;

            @Override
            public void run() {
                if (wave < 4) spots.forEach(FestivalGame.this::launch);
                else if (wave == 6) {
                    sky.forEach(siege::release);
                    cancel();
                }
                wave++;
            }
        }.runTaskTimer(plugin, 0L, 20L);
    }

    private void launch(Location at, Color color) {
        if (at.getWorld() == null) return;
        at.getWorld()
                .spawn(
                        at,
                        Firework.class,
                        fw -> {
                            FireworkMeta meta = fw.getFireworkMeta();
                            meta.addEffect(
                                    FireworkEffect.builder()
                                            .with(FireworkEffect.Type.BALL_LARGE)
                                            .withColor(color)
                                            .withFade(Color.WHITE)
                                            .trail(true)
                                            .flicker(true)
                                            .build());
                            meta.setPower(1);
                            fw.setFireworkMeta(meta);
                            fw.getPersistentDataContainer().set(ceremony, PersistentDataType.BYTE, (byte) 1);
                        });
    }

    @EventHandler(ignoreCancelled = true)
    public void ceremonyFirework(EntityDamageByEntityEvent e) {
        if (e.getDamager() instanceof Firework fw
                && fw.getPersistentDataContainer().has(ceremony, PersistentDataType.BYTE)) e.setCancelled(true);
    }

    /** "거점 85 · 정복 2", "LOGIC에게 함락 · 탈락" and so on. */
    static String describe(FestivalMatch.Standing s) {
        if (s.members() == 0) return "참가자 없음";
        String base =
                s.hp() > 0
                        ? "거점 " + s.hp()
                        : s.conqueredBy() == null ? "거점 함락" : s.conqueredBy() + "에게 함락";
        return base + (s.conquered() > 0 ? " · 정복 " + s.conquered() : "") + (s.alive() ? "" : " · 탈락");
    }

    private static Component standingLine(FestivalMatch.Standing s, int points) {
        var line =
                Component.text()
                        .append(Component.text(s.rank() + "위 ", s.rank() == 1 ? NamedTextColor.GOLD : NamedTextColor.YELLOW))
                        .append(Component.text(s.team(), FestivalSiege.TEXT.get(s.team())))
                        .append(Component.text("  " + describe(s), NamedTextColor.GRAY));
        if (points > 0) line.append(Component.text("  +" + points + "점", NamedTextColor.GREEN));
        return line.build();
    }

    /** "12:05", or "1:02:05" from an hour. */
    static String clock(long seconds) {
        long h = seconds / 3600, m = seconds % 3600 / 60, s = seconds % 60;
        return h > 0 ? String.format("%d:%02d:%02d", h, m, s) : String.format("%d:%02d", m, s);
    }

    /** Called every second: warns as the end nears and ends the round when its time is up. */
    public void tick() {
        quests.tick(System.currentTimeMillis());
        long endsAt = match.endsAt();
        if (!match.running() || endsAt <= 0) {
            lastSecondsLeft = -1;
            return;
        }
        long left = endsAt - System.currentTimeMillis();
        if (left <= 0) {
            lastSecondsLeft = -1;
            if (match.finish()) {
                Bukkit.broadcast(Component.text("경기 시간이 끝났습니다! 순위로 우승 동아리를 정합니다.", NamedTextColor.GOLD));
                announceWinner();
            }
            return;
        }
        int seconds = (int) ((left + 999) / 1000);
        if (lastSecondsLeft >= 0)
            for (int mark : WARNINGS)
                if (lastSecondsLeft > mark && seconds <= mark) warn(mark);
        lastSecondsLeft = seconds;
    }

    private void warn(int seconds) {
        if (seconds > 10) {
            String left = seconds % 60 == 0 ? seconds / 60 + "분" : seconds + "초";
            Bukkit.broadcast(Component.text("경기 종료까지 " + left + " 남았습니다.", NamedTextColor.YELLOW));
            for (Player q : Bukkit.getOnlinePlayers())
                q.playSound(q.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 1f, 1f);
            return;
        }
        Title title =
                Title.title(
                        Component.text(String.valueOf(seconds), NamedTextColor.RED),
                        Component.text("경기 종료까지", NamedTextColor.WHITE),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(900), Duration.ofMillis(200)));
        for (Player q : Bukkit.getOnlinePlayers()) {
            q.showTitle(title);
            q.playSound(q.getLocation(), Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 1.5f);
        }
    }

    private void status(CommandSender sender) {
        String phase =
                switch (match.phase()) {
                    case WAITING -> "대기 중";
                    case RUNNING -> "진행 중";
                    case FINISHED -> "끝남";
                };
        long left = match.running() && match.endsAt() > 0 ? Math.max(0, match.endsAt() - System.currentTimeMillis()) : -1;
        sender.sendMessage(
                "곰솔제 " + match.round() + "번째 경기 · " + phase
                        + (left >= 0 ? " · 남은 시간 " + clock((left + 999) / 1000) : "")
                        + (match.winner().isEmpty() ? "" : " · 우승 " + match.winner()));
        if (match.phase() == FestivalMatch.Phase.WAITING) return;
        for (FestivalMatch.Standing s : match.standings())
            sender.sendMessage(standingLine(s, match.phase() == FestivalMatch.Phase.FINISHED ? points(s) : 0));
        if (sender instanceof Player player) showContribution(player);
    }

    private void showContribution(Player player) {
        UUID id = player.getUniqueId();
        if (match.team(id) == null) return;
        FestivalMatch.Contribution stats = match.contribution(id);
        int rank = match.contributionRank(id);
        String score = "내 거점 기여도 " + stats.total() + "점" + (rank > 0 ? " · " + rank + "위" : "");
        String details = " | 피해 " + stats.damage() + " · 수리 " + stats.repaired() + " · 정복 " + stats.conquests() + "곳";
        player.sendMessage(Component.text(score, NamedTextColor.GOLD).append(Component.text(details, NamedTextColor.WHITE)));
    }

    private void end(CommandSender sender) {
        if (!match.finish()) {
            sender.sendMessage("진행 중인 경기가 없습니다.");
            return;
        }
        lastSecondsLeft = -1;
        Bukkit.broadcast(Component.text("운영진이 경기를 끝냈습니다. 지금 순위로 우승 동아리를 정합니다.", NamedTextColor.GOLD));
        announceWinner();
    }

    private void setTime(CommandSender sender, String[] args) {
        int minutes;
        try {
            minutes = args.length == 2 ? Integer.parseInt(args[1]) : -1;
        } catch (NumberFormatException e) {
            minutes = -1;
        }
        if (minutes < 0 || minutes > 24 * 60) {
            sender.sendMessage("/축제 시간 <분> — 지금부터 남은 경기 시간. 0이면 시간 제한 없이 진행합니다.");
            return;
        }
        if (!match.setEndsAt(minutes == 0 ? 0 : System.currentTimeMillis() + minutes * 60_000L)) {
            sender.sendMessage("진행 중인 경기가 없습니다.");
            return;
        }
        lastSecondsLeft = -1;
        Bukkit.broadcast(
                Component.text(
                        minutes == 0 ? "이번 경기는 시간 제한 없이 진행합니다." : "경기 종료까지 남은 시간을 " + minutes + "분으로 바꿨습니다.",
                        NamedTextColor.YELLOW));
        siege.refresh();
    }

    private void reset(CommandSender sender, boolean confirmed) {
        if (!confirmed) {
            sender.sendMessage("/축제 초기화 확인 — 지금 경기 기록을 지우고 새 경기를 준비합니다.");
            sender.sendMessage(" · 지난 경기 참가자의 가방, 엔더 상자, 의뢰 기록을 비우고 학교로 보냅니다. 접속하지 않은 사람은 다음 접속 때 비웁니다.");
            sender.sendMessage(" · 플레이어가 놓은 다리를 천천히 치웁니다. 동아리 점수와 동아리 소속은 그대로입니다.");
            return;
        }
        int round = match.round();
        match.reset();
        // Only once the reset is saved, so a failed write leaves the running round untouched.
        broadcast.stop();
        siege.clear();
        quests.clearScenes();
        recalls.values().forEach(BukkitTask::cancel);
        recalls.clear();
        lastSecondsLeft = -1;
        try {
            supply.reset(match.round());
        } catch (IllegalStateException e) {
            // The counts are already cleared in memory, and a restart drops counts of an older round.
            plugin.getLogger().warning("학교 의뢰 기록을 저장하지 못했습니다. 정리는 계속합니다: " + e.getMessage());
        }
        Set<UUID> cleared = match.takeWipes(Bukkit.getOnlinePlayers().stream().map(Player::getUniqueId).toList());
        for (Player p : Bukkit.getOnlinePlayers()) {
            if (cleared.contains(p.getUniqueId())) clearForNewRound(p);
            else offerClub(p);
        }
        siege.refresh();
        Bukkit.broadcast(
                Component.text(round + "번째 경기를 정리했습니다. 운영진이 새 경기를 시작할 때까지 기다려 주세요.", NamedTextColor.GOLD));
        sender.sendMessage(
                "초기화했습니다. 접속 중인 참가자 " + cleared.size() + "명을 정리했고, " + match.pendingWipes()
                        + "명은 다음 접속 때 정리합니다. 다리는 지금부터 치웁니다.");
        sweepBridges(sender);
    }

    /** Someone who first joined after the round had ended could not pick a club then; ask again. */
    private void offerClub(Player p) {
        PlayerData data = PlayerManager.getInstance().getPlayerData(p);
        if (auth(p) && data != null && !data.hasClub()) ClubGUI.openClubGUI(p);
    }

    /** Leaves nothing from the previous round: items, quest progress, spectator mode. */
    private void clearForNewRound(Player p) {
        p.closeInventory();
        p.setItemOnCursor(null);
        p.getInventory().clear();
        p.getEnderChest().clear();
        PersistentDataContainer data = p.getPersistentDataContainer();
        data.remove(lastCombat);
        data.remove(new NamespacedKey(plugin, FestivalRules.KEPT_ITEMS));
        quests.forgetAccepted(p);
        // Quests that run in conversations keep their progress in BetonQuest; main.yml lists what to reset.
        if (Bukkit.getPluginManager().isPluginEnabled("BetonQuest"))
            Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "bq action " + p.getName() + " default>new_round");
        for (PotionEffect effect : p.getActivePotionEffects()) p.removePotionEffect(effect.getType());
        p.setFireTicks(0);
        if (!p.isDead()) plugin.getStatManager().heal(p, 20);
        p.setFoodLevel(20);
        if (p.getGameMode() == GameMode.SPECTATOR) p.setGameMode(MapConfig.authGameModeAfter);
        if (auth(p) && !p.isDead()) p.teleport(MapConfig.firstSpawnLocation(mainWorld()));
        p.sendMessage("새 경기를 위해 지난 경기의 가방과 의뢰 기록을 비웠습니다.");
    }

    /** Cuts the land to the {@code island} outline and fills the void around it with the sea. */
    private void makeSea(CommandSender sender, boolean confirmed) {
        if (settings.sea == null) {
            sender.sendMessage("festival.yml 에 sea 설정이 없습니다.");
            return;
        }
        if (seaJob != null) {
            sender.sendMessage("바다 작업이 이미 진행 중입니다.");
            return;
        }
        if (!settings.sea.floor().isSolid()) {
            sender.sendMessage("sea.floor 는 단단한 블록이어야 합니다: " + settings.sea.floor());
            return;
        }
        if (!FestivalSea.fits(mainWorld(), settings)) {
            sender.sendMessage(
                    "월드 바닥(Y "
                            + mainWorld().getMinHeight()
                            + ")이 가까워서 이 깊이의 바다를 만들 수 없습니다. sea.level 은 바닥보다 "
                            + (FestivalSeabed.deepest(settings) + FestivalSeabed.UNDER_FLOOR)
                            + "칸 이상 높아야 합니다.");
            return;
        }
        var area = settings.sea.area();
        if (!confirmed) {
            sender.sendMessage(
                    "X "
                            + area.minX()
                            + "~"
                            + area.maxX()
                            + ", Z "
                            + area.minZ()
                            + "~"
                            + area.maxZ()
                            + " 범위를 수면 높이 "
                            + settings.sea.level()
                            + ", 깊이 약 "
                            + settings.sea.depth()
                            + "칸의 바다로 만듭니다."
                            + (settings.island == null
                                    ? ""
                                    : " 본섬 윤곽(island) 밖의 땅과 건물은 모두 깎여 바다가 됩니다.")
                            + " 되돌릴 수 없으니 먼저 서버를 끄고 월드를 백업하세요. 진행하려면 /축제 바다 확인");
            return;
        }
        sender.sendMessage("바다 작업을 시작합니다. 끝나면 결과를 알려 드립니다.");
        seaJob =
                new FestivalSea(
                                plugin,
                                mainWorld(),
                                settings,
                                sender,
                                () -> match.phase() == FestivalMatch.Phase.WAITING,
                                () -> seaJob = null)
                        .runTaskTimer(plugin, 1L, 1L);
    }

    /** Removes the bridge blocks players placed, a few chunks per tick, until a new round starts. */
    private void sweepBridges(CommandSender sender) {
        if (sweep != null) sweep.cancel();
        World world = mainWorld();
        var area = settings.arena;
        List<int[]> chunks = new ArrayList<>();
        for (int cx = area.minX() >> 4; cx <= area.maxX() >> 4; cx++)
            for (int cz = area.minZ() >> 4; cz <= area.maxZ() >> 4; cz++)
                chunks.add(new int[] {cx, cz});
        String namespace = plugin.getName().toLowerCase(Locale.ROOT);
        sweep =
                new BukkitRunnable() {
                    int next, removed;

                    @Override
                    public void run() {
                        if (match.phase() != FestivalMatch.Phase.WAITING) {
                            done("새 경기가 시작되어 다리 정리를 멈췄습니다. ");
                            return;
                        }
                        // Both the check and the load may read the disk, so each has a limit per tick.
                        for (int n = 0, checked = 0; n < 4 && checked < 16 && next < chunks.size(); next++, checked++) {
                            int[] spot = chunks.get(next);
                            if (!world.isChunkGenerated(spot[0], spot[1])) continue;
                            n++;
                            Chunk chunk = world.getChunkAt(spot[0], spot[1]);
                            PersistentDataContainer marks = chunk.getPersistentDataContainer();
                            for (NamespacedKey key : Set.copyOf(marks.getKeys())) {
                                if (!key.getNamespace().equals(namespace) || !key.getKey().startsWith(FestivalRules.BRIDGE))
                                    continue;
                                try {
                                    String placed = marks.get(key, PersistentDataType.STRING);
                                    String[] at = key.getKey().substring(FestivalRules.BRIDGE.length()).split("_");
                                    Block b = chunk.getBlock(
                                            Integer.parseInt(at[0]), Integer.parseInt(at[1]), Integer.parseInt(at[2]));
                                    if (b.getType().name().equals(placed)) {
                                        b.setType(Material.AIR);
                                        removed++;
                                    }
                                } catch (RuntimeException ignored) {
                                    // A mark we can't read: drop it rather than guess which block it meant.
                                }
                                marks.remove(key);
                            }
                        }
                        if (next >= chunks.size()) done("");
                    }

                    private void done(String why) {
                        cancel();
                        sweep = null;
                        String message = why + "플레이어가 놓은 다리 " + removed + "개를 치웠습니다.";
                        plugin.getLogger().info(message);
                        sender.sendMessage(message);
                    }
                }.runTaskTimer(plugin, 1L, 1L);
    }

    /** Opens the game for everyone with a club; those who log in later join on their own. */
    private void begin(CommandSender sender) {
        if (wildSpawn == null || !FestivalArena.ready(mainWorld(), settings)) {
            sender.sendMessage("야생, 학교 포털, 여섯 코어 및 귀환 발판을 확인하세요.");
            return;
        }
        // Imported school maps can have all six bases but no library lectern.
        var library = settings.library;
        var stand = library.block(mainWorld());
        if (settings.librarySecret != null && stand.getType().isAir())
            stand.setType(Material.LECTERN, false);
        if (!FestivalArena.refreshLibrary(mainWorld(), settings, hintBook)) {
            sender.sendMessage("지혜의 샘 " + library.x() + " " + library.y() + " " + library.z()
                    + " 위치에 빈 독서대를 놓아 주세요. 기존 블록과 책은 그대로 두었습니다.");
            if (settings.librarySecret != null) return;
        }
        Map<UUID, String> present = new HashMap<>();
        for (Player p : Bukkit.getOnlinePlayers())
            if (auth(p) && club(p) != null) present.put(p.getUniqueId(), club(p));
        expandSavedBorder();
        long endsAt =
                settings.timeLimitMinutes > 0
                        ? System.currentTimeMillis() + settings.timeLimitMinutes * 60_000L
                        : 0;
        if (match.start(settings.health, present, settings.layout, endsAt)) {
            try {
                supply.begin(match.round(), System.currentTimeMillis());
            } catch (IllegalStateException e) {
                // The round has already started; the new counts are in memory.
                plugin.getLogger().warning("학교 의뢰 기록을 저장하지 못했습니다. 경기는 그대로 시작합니다: " + e.getMessage());
            }
            lastSecondsLeft = -1;
            List<String> missing = quests.missingSceneBlocks(mainWorld());
            if (!missing.isEmpty())
                sender.sendMessage("전설 장면에 쓸 블록이 없어 그 조각을 얻을 수 없습니다. 이 자리에 블록을 놓으세요: " + String.join(" / ", missing));
            Bukkit.broadcastMessage(
                    "곰솔제 동아리 거점전이 시작되었습니다!"
                            + (endsAt > 0 ? " 경기 시간은 " + settings.timeLimitMinutes + "분입니다." : ""));
            siege.refresh();
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equals("축제")) {
            String op = args.length == 0 ? "상태" : args[0];
            if (op.equals("상태")) {
                status(sender);
                return true;
            }
            if (!sender.hasPermission("ishsrpg.festival.admin")) {
                sender.sendMessage("축제 운영 권한이 필요합니다.");
                return true;
            }
            switch (op) {
                case "종료" -> {
                    end(sender);
                    return true;
                }
                case "초기화" -> {
                    reset(sender, args.length > 1 && args[1].equals("확인"));
                    return true;
                }
                case "시간" -> {
                    setTime(sender, args);
                    return true;
                }
                case "속도" -> {
                    showPacing(sender);
                    return true;
                }
                case "비밀초기화" -> {
                    Player target = args.length == 2 ? BedrockSupport.findOnline(args[1]) : null;
                    if (target == null) sender.sendMessage("/축제 비밀초기화 <접속 중인 플레이어>");
                    else if (quests.forgetSecret(target))
                        sender.sendMessage(target.getName() + "님의 지혜의 샘 비밀 기록을 지웠습니다.");
                    else sender.sendMessage(target.getName() + "님은 아직 지혜의 샘 비밀을 모릅니다.");
                    return true;
                }
                default -> {}
            }
            if (List.of("설치", "시작", "철거", "바다").contains(op)
                    && match.phase() != FestivalMatch.Phase.WAITING) {
                sender.sendMessage("이미 시작한 경기입니다. 새 경기는 /축제 초기화 확인 뒤에 시작합니다.");
                return true;
            }
            if (List.of("설치", "철거", "시작").contains(op) && seaJob != null) {
                sender.sendMessage("바다 작업이 끝난 뒤에 다시 입력하세요.");
                return true;
            }
            if (op.equals("철거")) {
                int removed = FestivalArena.remove(mainWorld(), settings);
                sender.sendMessage("리허설 섬 블록 " + removed + "개를 치웠습니다. 학교 포털과 독서대는 그대로입니다.");
            } else if (op.equals("바다")) {
                makeSea(sender, args.length > 1 && args[1].equals("확인"));
            } else if (op.equals("설치")) {
                try {
                    FestivalArena.install(mainWorld(), settings, hintBook);
                    quests.installScenes(mainWorld());
                    sender.sendMessage("여섯 섬과 포털, 지혜의 샘 독서대, 전설 장면의 냄비와 책장을 준비했습니다.");
                } catch (IllegalArgumentException e) {
                    sender.sendMessage(e.getMessage());
                }
            } else if (op.equals("시작")) {
                begin(sender);
            } else
                sender.sendMessage(
                        "/축제 상태 · 설치 · 철거 · 바다 · 시작 · 시간 <분> · 종료 · 초기화 · 속도 · 비밀초기화 <플레이어>");
            return true;
        }
        if (sender instanceof Player p) travel(p, cmd.getName().equals("거점") ? Trip.BASE : Trip.SCHOOL);
        return true;
    }
}
