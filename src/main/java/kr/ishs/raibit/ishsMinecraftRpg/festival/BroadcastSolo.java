package kr.ishs.raibit.ishsMinecraftRpg.festival;

import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.util.Objects;
import java.util.UUID;

/** 모드가 없는 중계 계정. 관전 모드로 카메라를 직접 따라다니며 한 곳을 비춘다. */
final class BroadcastSolo extends BroadcastView {
    private BroadcastTake take;
    private UUID approaching;
    private long movedAt;

    BroadcastSolo(FestivalGame game, Player screen, GameMode previous) {
        super(game, screen, previous);
    }

    @Override
    void show(BroadcastDirector director, BroadcastDirector.Shot first, BroadcastDirector.Shot second,
              boolean firstPerson, long now) {
        if (take == null || !Objects.equals(take.shot, first)) {
            if (take != null) take.close();
            take = new BroadcastTake(game, screen, first);
            approaching = null;
        }
        take.firstPerson(firstPerson);
        boolean packed = game.plugin.itemPacks().loaded(screen);
        game.plugin.getStatManager().notice(screen, BroadcastCaption.render(take.caption(director.fixed(), packed), packed));
    }

    @Override
    void frame(BroadcastDirector director, long now) {
        transition.frame();
        take.film(now, false);
        if ((take.eye() == null || !attach(take.eye(), now)) && take.shot != null && take.shot.player() != null)
            director.unavailable(take.shot.player(), now);
    }

    /** 다른 월드나 먼 청크로 옮길 때는 클라이언트가 카메라를 볼 수 있게 된 뒤에 시점을 붙인다. */
    private boolean attach(Entity eye, long now) {
        if (near(eye) && eye.isTrackedBy(screen)) {
            approaching = null;
            if (!eye.equals(screen.getSpectatorTarget())) screen.setSpectatorTarget(eye);
            return true;
        }
        UUID id = eye.getUniqueId();
        if (id.equals(approaching)) {
            if (now - movedAt < PATIENCE) return true;
            approaching = null;
            return false;
        }
        detach();
        approaching = id;
        movedAt = now;
        return near(eye) || screen.teleport(take.seat());
    }

    private boolean near(Entity eye) {
        return eye.getWorld() == screen.getWorld()
                && eye.getLocation().distanceSquared(screen.getLocation()) <= 32 * 32;
    }

    // 고정 관전 중에는 서버가 선수를 따라 중계 계정도 옮기므로 선수 이동 전에 화면을 덮는다.
    @Override
    void teleporting(Player player, Location from, Location to) {
        if (player != screen && !player.equals(screen.getSpectatorTarget())) return;
        if (from.getWorld() == to.getWorld() && from.distanceSquared(to) <= 32 * 32) return;
        transition.begin(to, take == null ? "학교 전경" : take.title());
    }

    // 멀리 이동하면 클라이언트가 같은 선수의 엔티티를 새로 만든다. 생성 패킷이 도착한 뒤 시점을 다시 붙인다.
    @Override
    void tracked(Player target) {
        if (!target.equals(screen.getSpectatorTarget())) return;
        Bukkit.getScheduler().runTask(game.plugin, () -> {
            if (game.broadcast.active(screen) && target.equals(screen.getSpectatorTarget())) detach();
        });
    }

    private void detach() {
        if (screen.getGameMode() == GameMode.SPECTATOR && screen.getSpectatorTarget() != null)
            screen.setSpectatorTarget(null);
    }

    @Override
    void close() {
        super.close();
        if (take != null) take.close();
        if (!screen.isOnline()) return;
        detach();
        screen.sendActionBar(Component.empty());
    }
}
