package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.command.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.server.ServerLoadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitTask;

import java.util.*;

public final class FestivalGame implements CommandExecutor, Listener {
    final IshsMinecraftRpg plugin;
    public final FestivalMatch match;
    public final SchoolQuests quests;
    public final FestivalSiege siege;
    private FestivalSettings settings;
    private World wild;
    private Location wildSpawn;
    private final NamespacedKey lastCombat;
    private final NamespacedKey hintBook;
    private final Map<UUID, BukkitTask> recalls = new HashMap<>();

    public FestivalGame(IshsMinecraftRpg plugin) throws Exception {
        this.plugin = plugin;
        match = new FestivalMatch(plugin.getDataFolder().toPath().resolve("state/festival.yml"));
        match.load();
        lastCombat = new NamespacedKey(plugin, "festival_combat_until");
        hintBook = new NamespacedKey(plugin, "festival_library_book");
        quests = new SchoolQuests(this);
        reload();
        match.rememberMaxHealth(settings.health);
        siege = new FestivalSiege(this);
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
        Set<String> missing = new TreeSet<>(next.weapons.keySet());
        missing.addAll(next.legendary);
        missing.removeAll(itemIds);
        if (!missing.isEmpty())
            throw new IllegalArgumentException("items.yml에서 거점 아이템을 확인하세요: " + missing);
        var stations = plugin.loadYaml("npcs.yml").getConfigurationSection("npcs");
        if (stations == null) throw new IllegalArgumentException("npcs.yml의 npcs 항목을 확인하세요");
        quests.load(plugin.loadYaml("festival-quests.yml"), itemIds, stations.getKeys(false));
        settings = next;
        if (wild != null) FestivalArena.refreshLibrary(mainWorld(), settings, hintBook);
    }

    public FestivalSettings settings() {
        return settings;
    }

    public static World mainWorld() {
        return Bukkit.getWorld(NamespacedKey.minecraft("overworld"));
    }

    public static boolean isMain(World w) {
        return w != null && w.getKey().equals(NamespacedKey.minecraft("overworld"));
    }

    public boolean isWild(World w) {
        return w != null && w.getKey().equals(settings.wildKey);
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
                        return;
                    }
                }
        }
        plugin.getLogger().warning("야생 스폰 주변에 안전한 땅이 없습니다. 야생 스폰을 지정한 뒤 다시 시작하세요.");
    }

    public void afterAuth(Player player) {
        UUID id = player.getUniqueId();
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
        if (!auth(p) || !match.joinable(team)) return false;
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

    public void cancelRecall(Player player) {
        BukkitTask task = recalls.remove(player.getUniqueId());
        if (task != null) {
            task.cancel();
            player.sendMessage("귀환이 취소되었습니다.");
        }
    }

    private Location destination(Player player, boolean home) {
        if (!home) return MapConfig.firstSpawnLocation(mainWorld());
        String team = match.team(player.getUniqueId());
        if (!playing(player) || match.hp(team) == 0) return null;
        return settings.bases.get(team).home().center(mainWorld());
    }

    private void recall(Player p, boolean home) {
        if (!auth(p)) {
            p.sendMessage("인증 후 이동할 수 있습니다.");
            return;
        }
        if (destination(p, home) == null) {
            p.sendMessage("귀환할 수 있는 자기 동아리 거점이 없습니다.");
            return;
        }
        long until =
                p.getPersistentDataContainer()
                        .getOrDefault(lastCombat, PersistentDataType.LONG, 0L);
        if (until > System.currentTimeMillis() || p.isInsideVehicle()) {
            p.sendMessage("전투가 끝나고 탈것에서 내린 뒤 귀환하세요.");
            return;
        }
        if (recalls.containsKey(p.getUniqueId())) return;
        p.sendMessage(settings.warmupSeconds + "초간 제자리에 있으면 귀환합니다.");
        recalls.put(
                p.getUniqueId(),
                Bukkit.getScheduler()
                        .runTaskLater(
                                plugin,
                                () -> {
                                    recalls.remove(p.getUniqueId());
                                    Location target = destination(p, home);
                                    if (target != null
                                            && p.isOnline()
                                            && auth(p)
                                            && !p.isDead()
                                            && !p.isInsideVehicle()
                                            && p.teleport(target))
                                        p.sendMessage(home ? "자기 동아리 거점에 도착했습니다." : "학교에 도착했습니다.");
                                },
                                Math.max(1, settings.warmupSeconds * 20L)));
    }

    public void portal(Player p) {
        if (!playing(p) || wildSpawn == null) {
            p.sendMessage("진행 중인 경기의 참가자가 이용할 수 있습니다.");
            return;
        }
        cancelRecall(p);
        if (p.teleport(wildSpawn)) p.sendMessage("야생에 도착했습니다. 적팀과 교전할 수 있습니다. 귀환은 /학교 또는 /거점");
    }

    public void attack(Player p, String target, ItemStack item) {
        siege.useOnCore(p, target, item);
    }

    public void announceWinner() {
        if (match.phase() == FestivalMatch.Phase.FINISHED)
            Bukkit.broadcastMessage("곰솔제 최종 우승 동아리 — " + match.winner());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (cmd.getName().equals("축제")) {
            String op = args.length == 0 ? "상태" : args[0];
            if (op.equals("상태")) {
                sender.sendMessage(
                        "곰솔제 "
                                + match.phase()
                                + (match.winner().isEmpty() ? "" : " · 우승 " + match.winner()));
                if (match.phase() != FestivalMatch.Phase.WAITING)
                    for (String t : FestivalMatch.TEAMS)
                        sender.sendMessage(
                                t
                                        + " · "
                                        + (match.hp(t) > 0
                                                ? "거점 HP " + match.hp(t)
                                                : "정복한 팀 " + match.conqueredBy(t)));
                return true;
            }
            if (!sender.hasPermission("ishsrpg.festival.admin")) {
                sender.sendMessage("축제 운영 권한이 필요합니다.");
                return true;
            }
            if (op.equals("비밀초기화")) {
                Player target = args.length == 2 ? Bukkit.getPlayerExact(args[1]) : null;
                if (target == null) sender.sendMessage("/축제 비밀초기화 <접속 중인 플레이어>");
                else if (quests.forgetSecret(target))
                    sender.sendMessage(target.getName() + "님의 지혜의 샘 비밀 기록을 지웠습니다.");
                else sender.sendMessage(target.getName() + "님은 아직 지혜의 샘 비밀을 모릅니다.");
                return true;
            }
            if (match.phase() != FestivalMatch.Phase.WAITING) {
                sender.sendMessage("이미 시작한 경기입니다.");
                return true;
            }
            if (op.equals("설치")) {
                try {
                    FestivalArena.install(mainWorld(), settings, hintBook);
                    sender.sendMessage("여섯 섬과 포털, 지혜의 샘 독서대를 준비했습니다.");
                } catch (IllegalArgumentException e) {
                    sender.sendMessage(e.getMessage());
                }
            } else if (op.equals("시작")) {
                if (wildSpawn == null || !FestivalArena.ready(mainWorld(), settings)) {
                    sender.sendMessage("야생, 학교 포털, 여섯 코어 및 귀환 발판을 확인하세요.");
                    return true;
                }
                Map<UUID, String> present = new HashMap<>();
                for (Player p : Bukkit.getOnlinePlayers())
                    if (auth(p) && club(p) != null) present.put(p.getUniqueId(), club(p));
                expandSavedBorder();
                if (match.start(settings.health, present, settings.layout)) {
                    Bukkit.broadcastMessage("곰솔제 동아리 거점전이 시작되었습니다!");
                    siege.refresh();
                }
            } else sender.sendMessage("/축제 상태 · 설치 · 시작 · 비밀초기화 <플레이어>");
            return true;
        }
        if (sender instanceof Player p) recall(p, cmd.getName().equals("거점"));
        return true;
    }
}
