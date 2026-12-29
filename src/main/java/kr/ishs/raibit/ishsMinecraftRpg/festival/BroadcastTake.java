package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/** 한 장면을 찍는 카메라와 자막. */
final class BroadcastTake {
    private final FestivalGame game;
    private final Player screen;
    private final BroadcastCamera camera;
    final BroadcastDirector.Shot shot;
    private boolean firstPerson;
    private boolean obstructed;
    private Entity eye;

    BroadcastTake(FestivalGame game, Player screen, BroadcastDirector.Shot shot) {
        this.game = game;
        this.screen = screen;
        this.shot = shot;
        camera = new BroadcastCamera(game.plugin, screen);
    }

    void firstPerson(boolean wanted) {
        if (firstPerson == wanted) return;
        firstPerson = wanted;
        obstructed = false;
        camera.cut();
    }

    /** 시점을 붙일 엔티티. 찍을 대상이 없으면 null이다. */
    Entity eye() {
        return eye;
    }

    void film(long now, boolean split) {
        eye = aim(now, split);
    }

    private Entity aim(long now, boolean split) {
        World world = FestivalGame.mainWorld();
        if (shot == null) return camera.orbit(MapConfig.firstSpawnLocation(world), true, now);
        Location base = shot.base() == null ? null : game.settings().bases.get(shot.base()).core().center(world);
        if (shot.player() == null) return camera.orbit(base, false, now);
        Player target = live(shot.player());
        if (target == null) return null;
        if (!firstPerson && !obstructed) {
            Player rival = shot.opponent() == null ? null : live(shot.opponent());
            Location other = rival == null ? base : rival.getLocation().add(0, 1.15, 0);
            Entity lens = camera.follow(target, other, now, split && base != null);
            if (lens != null) return lens;
            camera.cut();
            obstructed = true;
        }
        return target;
    }

    private Player live(java.util.UUID id) {
        Player player = Bukkit.getPlayer(id);
        return player != null && game.broadcast.live(player) && screen.canSee(player) ? player : null;
    }

    /** 카메라 엔티티가 클라이언트에 생기도록 중계 계정이 먼저 가 있을 자리. */
    Location seat() {
        // 참가자와 같은 위치에서 청크를 기다리면 화면 전체에 얼굴 안쪽이 보인다.
        Location view = eye.getLocation();
        if (eye instanceof Player target) {
            Location at = target.getEyeLocation();
            view = at.clone();
            view.setPitch(0);
            var behind = view.getDirection().multiply(-1);
            if (at.getWorld().rayTraceBlocks(at, behind, 3, FluidCollisionMode.NEVER, true) == null) {
                view.add(behind.multiply(2.5));
            } else {
                view.add(0, 1, 0);
                view.setPitch(45);
            }
        }
        return view.subtract(0, screen.getEyeHeight(), 0);
    }

    String title() {
        if (shot != null && shot.base() != null) {
            if (game.match.phase() != FestivalMatch.Phase.FINISHED) return shot.base() + " 거점";
            return game.match.winners().size() == 1 ? shot.base() + " 우승" : "공동 우승";
        }
        String team = shot == null ? null : game.match.team(shot.player());
        return team == null ? "학교 전경" : team;
    }

    String caption(boolean fixed, boolean packed) {
        if (game.match.phase() == FestivalMatch.Phase.FINISHED)
            return game.match.winners().size() == 1 ? game.match.winner() + "  우승" : "공동 우승";
        if (shot == null) return game.match.running() ? "참가자 대기" : "곰솔제  경기 준비 중";
        if (shot.player() == null) return baseCaption(shot.base(), null);
        Player target = Bukkit.getPlayer(shot.player());
        if (target == null) return "시점 전환";
        if (shot.base() != null) return baseCaption(shot.base(), game.match.team(shot.player()));
        boolean pov = firstPerson || obstructed;
        Player rival = shot.opponent() == null ? null : Bukkit.getPlayer(shot.opponent());
        if (rival != null) {
            boolean swap = !pov && camera.opponentLeft();
            return fighter(swap ? rival : target, packed) + "  VS  " + fighter(swap ? target : rival, packed);
        }
        return (fixed ? "고정 시점" : pov ? "선수 시점" : "추적") + "  |  " + fighter(target, packed);
    }

    private String baseCaption(String base, String attacker) {
        String captor = game.match.conqueredBy(base);
        if (captor != null) return captor + "  |  " + base + " 거점 정복";
        int max = game.match.maxHealth(game.settings().health);
        String label = attacker == null ? base + " 거점" : attacker + "  공격  " + base;
        return label + "  " + game.match.hp(base) + "/" + max;
    }

    private String fighter(Player p, boolean packed) {
        double max = p.getAttribute(Attribute.MAX_HEALTH).getValue();
        int percent = (int) Math.ceil(100 * p.getHealth() / max);
        return BroadcastCaption.name(p.getName(), game.match.team(p.getUniqueId()), packed) + " " + percent + "%";
    }

    void close() {
        camera.cut();
        eye = null;
    }
}
