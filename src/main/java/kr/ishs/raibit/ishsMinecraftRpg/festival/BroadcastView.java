package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.UUID;

/** 중계 계정 하나의 관전 시점과 전환 화면. */
final class BroadcastView {
    private final FestivalGame game;
    final Player screen;
    final GameMode previous;
    private final BroadcastCamera camera;
    private final BroadcastTransition transition;
    private BroadcastDirector.Shot shot;
    private boolean firstPerson;
    private boolean obstructed;
    private UUID approaching;
    private long movedAt;

    BroadcastView(FestivalGame game, Player screen, GameMode previous) {
        this.game = game;
        this.screen = screen;
        this.previous = previous;
        camera = new BroadcastCamera(game.plugin, screen);
        transition = new BroadcastTransition(screen);
    }

    boolean valid() {
        return screen.isOnline() && !screen.isDead() && game.auth(screen)
                && screen.hasPermission(FestivalBroadcast.PERMISSION)
                && FestivalBroadcast.eligible(game.match, screen.getUniqueId(), FestivalGame.club(screen))
                && screen.getGameMode() == GameMode.SPECTATOR;
    }

    boolean ready() {
        return !transition.covering() && screen.getSpectatorTarget() != null;
    }

    boolean showing(BroadcastDirector.Shot next) {
        return Objects.equals(shot, next);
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
            if (!game.broadcast.active(screen)) return;
            if (target.equals(screen.getSpectatorTarget())) detach();
            else if (!target.getUniqueId().equals(approaching)) return;
            game.broadcast.tick();
        });
    }

    String update(BroadcastDirector.Shot next, boolean pov, BroadcastDirector director, long now) {
        select(next, pov);
        if (game.match.phase() == FestivalMatch.Phase.FINISHED)
            return game.match.winners().size() == 1 ? game.match.winner() + "  우승" : "공동 우승";
        if (shot == null) return game.match.running() ? "참가자 대기" : "곰솔제  경기 준비 중";
        if (shot.player() == null) return baseCaption(shot.base(), null);
        Player target = Bukkit.getPlayer(shot.player());
        if (target == null || (firstPerson && !follow(target, now))) {
            director.unavailable(shot.player(), now);
            return "시점 전환";
        }
        if (shot.base() != null) return baseCaption(shot.base(), game.match.team(shot.player()));
        Player rival = shot.opponent() == null ? null : Bukkit.getPlayer(shot.opponent());
        if (rival != null) {
            boolean swap = !firstPerson && camera.opponentLeft();
            return fighter(swap ? rival : target) + "  VS  " + fighter(swap ? target : rival);
        }
        String mode = director.fixed() ? "고정 시점" : firstPerson ? "선수 시점" : "추적";
        return mode + "  |  " + fighter(target);
    }

    private String baseCaption(String base, String attacker) {
        String captor = game.match.conqueredBy(base);
        if (captor != null) return captor + "  |  " + base + " 거점 정복";
        int max = game.match.maxHealth(game.settings().health);
        String label = attacker == null ? base + " 거점" : attacker + "  공격  " + base;
        return label + "  " + game.match.hp(base) + "/" + max;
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

    void frame(boolean split) {
        if (!screen.isOnline() || screen.isDead()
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
        if (target == null || !game.broadcast.live(target) || !screen.canSee(target)) return;
        Player rival = shot.opponent() == null ? null : Bukkit.getPlayer(shot.opponent());
        Location other = rival != null && game.broadcast.live(rival) && screen.canSee(rival)
                ? rival.getLocation().add(0, 1.15, 0) : base;
        if (!camera.follow(target, other, now, split && base != null)) {
            camera.cut();
            obstructed = true;
            firstPerson = true;
            follow(target, now);
        }
    }

    void caption(Component text) {
        game.plugin.getStatManager().notice(screen, text);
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

    void close() {
        if (screen.isOnline()) detach();
        camera.cut();
        transition.close();
        if (screen.isOnline()) screen.sendActionBar(Component.empty());
    }
}
