package kr.ishs.raibit.ishsMinecraftRpg.festival;

import org.bukkit.Chunk;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.List;

/** 에융실 화면을 그리는 중계 계정. */
abstract class BroadcastView {
    /** 새 장면으로 옮긴 뒤 지형과 엔티티가 도착할 때까지 기다리는 시간. */
    static final long PATIENCE = 3_000;
    final FestivalGame game;
    final Player screen;
    final GameMode previous;
    final BroadcastTransition transition;

    BroadcastView(FestivalGame game, Player screen, GameMode previous) {
        this.game = game;
        this.screen = screen;
        this.previous = previous;
        transition = new BroadcastTransition(screen);
    }

    boolean valid() {
        return screen.isOnline() && !screen.isDead() && game.auth(screen)
                && screen.hasPermission(FestivalBroadcast.PERMISSION)
                && FestivalBroadcast.eligible(game.match, screen.getUniqueId(), FestivalGame.club(screen))
                && screen.getGameMode() == GameMode.SPECTATOR;
    }

    /** 두 장면을 한 화면에 나란히 보여 줄 수 있는지 확인한다. */
    boolean together(BroadcastDirector.Shot a, BroadcastDirector.Shot b) {
        return false;
    }

    /** 사건이 없을 때 차례로 비출 참가자. */
    List<Player> cast(List<Player> live, BroadcastDirector director) {
        return live;
    }

    /** 1초마다, 그리고 사건이 생긴 틱에 장면과 자막을 정한다. */
    abstract void show(BroadcastDirector director, BroadcastDirector.Shot first, BroadcastDirector.Shot second,
                       boolean firstPerson, long now);

    /** 매 틱 카메라를 움직인다. */
    abstract void frame(BroadcastDirector director, long now);

    void teleporting(Player player, Location from, Location to) {}

    void tracked(Player target) {}

    /** 카메라 주변 청크가 클라이언트에 도착했는지 확인한다. */
    static boolean sent(Player viewer, Location at) {
        if (viewer.getWorld() != at.getWorld()) return false;
        int x = at.getBlockX() >> 4;
        int z = at.getBlockZ() >> 4;
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++)
                if (!viewer.isChunkSent(Chunk.getChunkKey(x + dx, z + dz))) return false;
        return true;
    }

    void close() {
        transition.close();
    }
}
