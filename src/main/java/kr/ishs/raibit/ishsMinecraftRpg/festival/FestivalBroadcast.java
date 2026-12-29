package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** 에융실 중계 계정의 관전 시점을 1초마다 확인한다. */
public final class FestivalBroadcast implements CommandExecutor {
    public static final String PERMISSION = "ishsrpg.festival.broadcast";
    private final FestivalGame game;
    private final NamespacedKey returnToSchool;
    private Player screen;
    private GameMode previous;
    private BroadcastDirector director;
    private BroadcastCamera camera;
    private BroadcastTransition transition;
    private BroadcastDirector.Shot shot;
    private boolean firstPerson;
    private boolean obstructed;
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
            camera = new BroadcastCamera(game.plugin, p);
            transition = new BroadcastTransition(p);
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
        if (screen == null) return;
        director.strike(attacker, base, game.match.hp(base) == 0, System.currentTimeMillis());
        // 화면 속 거점의 체력은 다음 1초 주기를 기다리지 않고 타격과 동시에 갱신한다.
        if (shot != null && base.equals(shot.base())) baseCaption(base, game.match.team(attacker));
    }

    // 고정 관전 중에는 서버가 선수를 따라 중계 계정도 옮기므로 선수 이동 전에 화면을 덮는다.
    void teleporting(Player player, Location from, Location to) {
        if (screen.getGameMode() != GameMode.SPECTATOR
                || (player != screen && !player.equals(screen.getSpectatorTarget()))) return;
        if (from.getWorld() == to.getWorld() && from.distanceSquared(to) <= 32 * 32) return;
        String scene = "학교 전경";
        if (shot != null && shot.base() != null) {
            scene = shot.base() + " 거점";
            if (game.match.phase() == FestivalMatch.Phase.FINISHED)
                scene = game.match.winners().size() == 1 ? shot.base() + " 우승" : "공동 우승";
        } else if (shot != null) {
            String team = game.match.team(shot.player());
            if (team != null) scene = team;
        }
        transition.begin(to, scene);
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
        long now = System.currentTimeMillis();
        if (game.match.phase() == FestivalMatch.Phase.FINISHED) {
            select(new BroadcastDirector.Shot(null, null, game.match.winners().getFirst()), false);
            caption(game.match.winners().size() == 1 ? game.match.winner() + "  우승" : "공동 우승");
            return;
        }
        List<UUID> live = Bukkit.getOnlinePlayers().stream()
                .filter(this::live).filter(screen::canSee).map(Player::getUniqueId).toList();
        var next = director.choose(live, now);
        select(next, director.firstPerson(now));
        if (shot == null) {
            caption(game.match.running() ? "참가자 대기" : "곰솔제  경기 준비 중");
        } else if (shot.player() == null) {
            baseCaption(shot.base(), null);
        } else {
            Player target = Bukkit.getPlayer(shot.player());
            if (target == null || (firstPerson && !follow(target, now))) {
                director.unavailable(shot.player(), now);
                caption("시점 전환");
                return;
            }
            Player rival = shot.opponent() == null ? null : Bukkit.getPlayer(shot.opponent());
            if (shot.base() != null) {
                baseCaption(shot.base(), game.match.team(shot.player()));
            } else if (rival != null) {
                boolean swap = !firstPerson && camera.opponentLeft();
                caption(fighter(swap ? rival : target) + "  VS  " + fighter(swap ? target : rival));
            } else {
                String mode = director.fixed() ? "고정 시점" : firstPerson ? "선수 시점" : "추적";
                caption(mode + "  |  " + fighter(target));
            }
        }
    }

    private void baseCaption(String base, String attacker) {
        String captor = game.match.conqueredBy(base);
        if (captor != null) {
            caption(captor + "  |  " + base + " 거점 정복");
            return;
        }
        int max = game.match.maxHealth(game.settings().health);
        String label = attacker == null ? base + " 거점" : attacker + "  공격  " + base;
        caption(label + "  " + game.match.hp(base) + "/" + max);
    }

    private String fighter(Player p) {
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        int percent = (int) Math.ceil(100 * p.getHealth() / max);
        return game.match.team(p.getUniqueId()) + " " + percent + "%";
    }

    private void select(BroadcastDirector.Shot next, boolean pov) {
        if (!Objects.equals(next, shot) || pov) obstructed = false;
        if (!Objects.equals(next, shot) || firstPerson != (pov || obstructed)) {
            camera.cut();
            approaching = null;
            shot = next;
            firstPerson = pov || obstructed;
        }
    }

    /** 화면 구도만 매 틱 조절한다. 전체 참가자 조회와 장면 선택은 초당 한 번만 한다. */
    public void frame() {
        if (screen == null || !screen.isOnline() || screen.isDead()
                || screen.getGameMode() != GameMode.SPECTATOR) return;
        transition.frame();
        if (firstPerson) return;
        long now = System.currentTimeMillis();
        World world = FestivalGame.mainWorld();
        if (shot == null) {
            camera.orbit(MapConfig.firstSpawnLocation(world), true, now);
            return;
        }
        Location base = shot.base() == null ? null : game.settings().bases.get(shot.base()).core().center(world);
        if (shot.player() == null) {
            camera.orbit(base, false, now);
            return;
        }
        Player target = Bukkit.getPlayer(shot.player());
        if (target == null || !live(target) || !screen.canSee(target)) return;
        Player rival = shot.opponent() == null ? null : Bukkit.getPlayer(shot.opponent());
        Location other = rival != null && live(rival) && screen.canSee(rival)
                ? rival.getLocation().add(0, 1.15, 0) : base;
        if (!camera.follow(target, other, now)) {
            camera.cut();
            obstructed = true;
            firstPerson = true;
            follow(target, now);
        }
    }

    private void caption(String text) {
        game.plugin.getStatManager().notice(screen, BroadcastCaption.render(text, game.plugin.itemPacks().loaded(screen)));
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
        camera.cut();
        camera = null;
        transition.close();
        if (screen.isOnline()) screen.sendActionBar(Component.empty());
        transition = null;
        shot = null;
        firstPerson = false;
        obstructed = false;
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
