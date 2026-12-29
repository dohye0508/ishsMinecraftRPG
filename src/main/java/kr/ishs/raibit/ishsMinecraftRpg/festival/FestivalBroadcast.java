package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;

import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.UUID;

/** 에융실 중계 계정의 관전 시점을 1초마다 확인한다. */
public final class FestivalBroadcast implements CommandExecutor {
    public static final String PERMISSION = "ishsrpg.festival.broadcast";
    private final FestivalGame game;
    private final NamespacedKey returnToSchool;
    private Player screen;
    private GameMode previous;
    private BroadcastDirector director;
    private UUID approaching;
    private long movedAt;

    FestivalBroadcast(FestivalGame game) {
        this.game = game;
        returnToSchool = new NamespacedKey(game.plugin, "broadcast_return");
    }

    public boolean active(Player player) {
        return screen == player;
    }

    boolean running() {
        return screen != null;
    }

    // 탈락한 참가자도 이번 경기의 소속이 남아 있다.
    static boolean eligible(FestivalMatch match, UUID id, String club) {
        return club == null && match.team(id) == null;
    }

    private boolean live(Player p) {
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
            p.sendMessage("경기에 참가하지 않은 무소속 계정으로 중계하세요.");
            return true;
        }
        if (screen != null && !active(p)) {
            p.sendMessage("다른 계정에서 중계 중입니다.");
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

        if (screen == null) {
            if (p.isDead() || p.isInsideVehicle()) {
                p.sendMessage("부활하거나 탈것에서 내린 뒤 중계하세요.");
                return true;
            }
            previous = p.getGameMode();
            p.setGameMode(GameMode.SPECTATOR);
            if (p.getGameMode() != GameMode.SPECTATOR) {
                p.sendMessage("관전 모드로 전환할 수 없습니다.");
                return true;
            }
            screen = p;
            director = new BroadcastDirector();
            p.getPersistentDataContainer().set(returnToSchool, PersistentDataType.BOOLEAN, true);
            game.cancelRecall(p);
            p.closeInventory();
        }
        director.pin(target == null ? null : target.getUniqueId());
        tick();
        return true;
    }

    void fight(UUID attacker, UUID victim) {
        if (screen != null) director.fight(attacker, victim, System.currentTimeMillis());
    }

    void strike(UUID attacker, String base) {
        if (screen != null) director.strike(attacker, base, game.match.hp(base) == 0, System.currentTimeMillis());
    }

    // 멀리 이동하면 클라이언트가 같은 선수의 엔티티를 새로 만든다. 생성 패킷이 도착한 뒤 시점을 다시 붙인다.
    void tracked(Player target) {
        if (!target.equals(screen.getSpectatorTarget()) && !target.getUniqueId().equals(approaching)) return;
        Bukkit.getScheduler().runTask(game.plugin, () -> {
            if (screen == null) return;
            if (target.equals(screen.getSpectatorTarget())) detach();
            else if (!target.getUniqueId().equals(approaching)) return;
            tick();
        });
    }

    void unavailable(Player p) {
        if (active(p)) {
            // 퇴장 중에는 월드를 옮길 수 없다. 다음 인증이 끝난 뒤 학교로 돌려보낸다.
            clear();
        } else if (screen != null && game.match.playing(p.getUniqueId())) {
            if (p.getUniqueId().equals(approaching)) approaching = null;
            director.unavailable(p.getUniqueId(), System.currentTimeMillis());
        }
    }

    public void tick() {
        if (screen == null) return;
        if (!screen.isOnline()) {
            clear();
            return;
        }
        if (screen.isDead()) return;
        if (!game.auth(screen) || !screen.hasPermission(PERMISSION)
                || !eligible(game.match, screen.getUniqueId(), FestivalGame.club(screen))
                || screen.getGameMode() != GameMode.SPECTATOR) {
            stop();
            return;
        }
        if (game.match.phase() == FestivalMatch.Phase.FINISHED) {
            overlook(game.match.winners().getFirst());
            caption("우승  " + game.match.winner());
            return;
        }
        List<UUID> live = Bukkit.getOnlinePlayers().stream()
                .filter(this::live).filter(screen::canSee).map(Player::getUniqueId).toList();
        long now = System.currentTimeMillis();
        var shot = director.choose(live, now);
        if (shot == null) {
            overlook(null);
            caption(game.match.running() ? "참가자를 기다리고 있습니다" : "경기 시작을 기다리고 있습니다");
        } else if (shot.base() != null) {
            overlook(shot.base());
            String captor = game.match.conqueredBy(shot.base());
            caption(captor == null ? shot.base() + " 거점 공격" : captor + "의 " + shot.base() + " 거점 정복");
        } else {
            Player target = Bukkit.getPlayer(shot.player());
            if (target == null || !follow(target, now)) {
                director.unavailable(shot.player(), now);
                caption("다음 참가자로 전환합니다");
                return;
            }
            caption((director.fixed() ? "고정" : "자동") + "  ·  " + game.match.team(shot.player()) + "  ·  " + target.getName());
        }
    }

    private void caption(String text) {
        game.plugin.getStatManager().notice(screen, "§6곰솔제 중계  §f" + text);
    }

    /** 다른 월드나 먼 청크로 옮길 때는 클라이언트가 참가자를 볼 수 있게 된 뒤에 카메라를 붙인다. */
    private boolean follow(Player target, long now) {
        if (screen.getWorld() != target.getWorld() || !target.isTrackedBy(screen)) {
            detach();
            UUID id = target.getUniqueId();
            if (id.equals(approaching)) {
                if (now - movedAt < 3_000) return true;
                approaching = null;
                return false;
            }
            approaching = id;
            movedAt = now;
            if (screen.teleport(approachView(target))) return true;
            approaching = null;
            return false;
        }
        approaching = null;
        if (target.equals(screen.getSpectatorTarget())) return true;
        screen.setSpectatorTarget(target);
        return target.equals(screen.getSpectatorTarget());
    }

    // 참가자와 같은 위치에서 청크를 기다리면 화면 전체에 얼굴 안쪽이 보인다.
    private Location approachView(Player target) {
        Location eye = target.getEyeLocation();
        Location view = eye.clone();
        view.setPitch(0);
        var behind = view.getDirection().multiply(-1);
        if (eye.getWorld().rayTraceBlocks(eye, behind, 3, FluidCollisionMode.NEVER, true) == null) {
            view.add(behind.multiply(2.5));
        } else {
            view.add(0, 1, 0);
            view.setPitch(45);
        }
        return view.subtract(0, screen.getEyeHeight(), 0);
    }

    private void overlook(String base) {
        detach();
        approaching = null;
        World world = FestivalGame.mainWorld();
        Location center = base == null ? MapConfig.firstSpawnLocation(world)
                : game.settings().bases.get(base).core().center(world);
        Location at = base == null ? center.clone().add(36, 40, 36) : center.clone().add(14, 12, 14);
        if (screen.getWorld() == world && screen.getLocation().distanceSquared(at) < 1) return;
        at.setDirection(center.toVector().subtract(at.toVector()));
        screen.teleport(at);
    }

    private void detach() {
        if (screen.getGameMode() == GameMode.SPECTATOR && screen.getSpectatorTarget() != null)
            screen.setSpectatorTarget(null);
    }

    public void stop() {
        if (screen == null) return;
        Player p = screen;
        detach();
        clear();
        restore(p, p.hasPermission(PERMISSION) ? previous : MapConfig.authGameModeAfter);
    }

    private void clear() {
        screen = null;
        director = null;
        approaching = null;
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
