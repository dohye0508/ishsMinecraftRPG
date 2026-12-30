package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;

import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** 에융실 중계의 시작과 종료, 장면 선택을 맡는다. */
public final class FestivalBroadcast implements CommandExecutor {
    public static final String PERMISSION = "ishsrpg.festival.broadcast";
    private final FestivalGame game;
    private final NamespacedKey returnToSchool;
    private BroadcastView view;
    private BroadcastDirector director;
    private boolean dirty;

    FestivalBroadcast(FestivalGame game) {
        this.game = game;
        returnToSchool = new NamespacedKey(game.plugin, "broadcast_return");
        Bukkit.getMessenger().registerOutgoingPluginChannel(game.plugin, BroadcastStage.CHANNEL);
    }

    public boolean active(Player player) {
        return view != null && view.screen == player;
    }

    boolean running() {
        return view != null;
    }

    // 탈락한 참가자도 이번 경기의 소속이 남아 있다.
    static boolean eligible(FestivalMatch match, UUID id, String club) {
        return club == null && match.team(id) == null;
    }

    boolean live(Player p) {
        return p.isOnline() && p.isValid() && !p.isDead() && game.field(p.getWorld()) && game.playing(p);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command cmd, String label, String[] args) {
        if (!(sender instanceof Player p) || !p.hasPermission(PERMISSION) || !game.auth(p)) {
            sender.sendMessage("인증을 마친 중계 담당자만 사용할 수 있습니다.");
            return true;
        }
        if (args.length == 1 && args[0].equals("종료")) {
            if (active(p)) stop();
            else p.sendMessage("중계 중이 아닙니다.");
            return true;
        }
        if (!eligible(game.match, p.getUniqueId(), FestivalGame.club(p))) {
            p.sendMessage("동아리에 소속된 계정으로는 중계할 수 없습니다. 동아리가 없는 계정으로 중계하세요.");
            return true;
        }
        if (view != null && view.screen != p) {
            p.sendMessage("다른 계정에서 중계하고 있습니다.");
            return true;
        }
        Player target = null;
        if (args.length == 2 && args[0].equals("고정")) {
            target = BedrockSupport.findOnline(args[1]);
            if (target == null || !live(target) || !p.canSee(target)) {
                p.sendMessage("현재 관전할 수 있는 참가자의 닉네임을 입력하세요.");
                return true;
            }
        } else if (args.length != 1 || !args[0].equals("자동")) {
            p.sendMessage("/중계 자동 · /중계 고정 <닉네임> · /중계 종료");
            return true;
        }

        if (view == null && !open(p)) return true;
        director.pin(target == null ? null : target.getUniqueId());
        tick();
        return true;
    }

    private boolean open(Player p) {
        if (p.isDead() || p.isInsideVehicle()) {
            p.sendMessage("부활하거나 탈것에서 내린 뒤 중계하세요.");
            return false;
        }
        GameMode previous = p.getGameMode();
        p.setGameMode(GameMode.SPECTATOR);
        if (p.getGameMode() != GameMode.SPECTATOR) {
            p.sendMessage("관전 모드로 전환할 수 없습니다.");
            return false;
        }
        p.getPersistentDataContainer().set(returnToSchool, PersistentDataType.BOOLEAN, true);
        game.cancelRecall(p);
        p.closeInventory();
        boolean modded = p.getListeningPluginChannels().contains(BroadcastStage.CHANNEL);
        if (modded && !BroadcastStage.tracksFarEnough(game.settings())) {
            p.sendMessage("spigot.yml의 entity-tracking-range를 모두 512로 바꾸고 서버를 다시 시작하면 두 곳을 함께 중계합니다.");
            modded = false;
        }
        view = modded ? new BroadcastStage(game, p, previous) : new BroadcastSolo(game, p, previous);
        director = new BroadcastDirector();
        return true;
    }

    void fight(UUID attacker, UUID victim) {
        if (view == null || director.fixed()) return;
        director.fight(attacker, victim, System.currentTimeMillis());
        dirty = true;
    }

    void strike(UUID attacker, String base) {
        if (view == null || director.fixed()) return;
        director.strike(attacker, base, game.match.hp(base) == 0, System.currentTimeMillis());
        dirty = true;
    }

    void teleporting(Player player, Location from, Location to) {
        view.teleporting(player, from, to);
    }

    void tracked(Player target) {
        view.tracked(target);
    }

    void unavailable(Player p) {
        if (view == null) return;
        if (view.screen == p) {
            view.close();
            view = null;
            director = null;
        } else if (game.match.playing(p.getUniqueId())) {
            director.unavailable(p.getUniqueId(), System.currentTimeMillis());
            dirty = true;
        }
    }

    public void tick() {
        dirty = false;
        if (view == null) return;
        if (!view.valid()) {
            stop();
            return;
        }
        long now = System.currentTimeMillis();
        if (game.match.phase() == FestivalMatch.Phase.FINISHED) {
            view.show(director, new BroadcastDirector.Shot(null, null, game.match.winners().getFirst()), null, false, now);
            return;
        }
        List<Player> live = new ArrayList<>(Bukkit.getOnlinePlayers());
        live.removeIf(p -> !live(p) || !view.screen.canSee(p));
        var first = director.choose(view.cast(live, director).stream().map(Player::getUniqueId).toList(), now, view::together);
        view.show(director, first, director.second(), director.firstPerson(now), now);
    }

    public void frame() {
        // 같은 틱의 여러 타격을 모아서 한 번만 선택한다.
        if (dirty) tick();
        if (view != null) view.frame(director, System.currentTimeMillis());
    }

    public void stop() {
        if (view == null) return;
        BroadcastView old = view;
        view = null;
        director = null;
        old.close();
        Player p = old.screen;
        if (p.isOnline() && !p.isDead())
            restore(p, p.hasPermission(PERMISSION) ? old.previous : MapConfig.authGameModeAfter);
    }

    void afterAuth(Player p) {
        if (p.getPersistentDataContainer().has(returnToSchool)) restore(p, MapConfig.authGameModeAfter);
    }

    private void restore(Player p, GameMode mode) {
        boolean auth = game.auth(p);
        World world = FestivalGame.mainWorld();
        if (!p.teleport(auth ? MapConfig.firstSpawnLocation(world) : MapConfig.authLocation(world))) {
            p.sendMessage("학교로 돌아갈 수 없습니다. 다시 접속하세요.");
            return;
        }
        p.setFallDistance(0);
        p.setGameMode(auth ? mode : MapConfig.authGameModeWaiting);
        p.getPersistentDataContainer().remove(returnToSchool);
        game.plugin.getStatManager().updateActionBar(p);
    }
}
