package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.MapConfig;
import kr.ishs.raibit.ishsMinecraftRpg.bedrock.BedrockSupport;

import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;

import java.util.UUID;

/** 두 관전 계정이 공유하는 중계 진행과 복귀 처리. */
public final class FestivalBroadcast implements CommandExecutor {
    public static final String PERMISSION = "ishsrpg.festival.broadcast";
    private final FestivalGame game;
    private final NamespacedKey returnToSchool;
    private BroadcastView main;
    private BroadcastView aux;
    private BroadcastDirector director;
    private boolean dirty;
    private UUID pair;
    private boolean paired;

    FestivalBroadcast(FestivalGame game) {
        this.game = game;
        returnToSchool = new NamespacedKey(game.plugin, "broadcast_return");
    }

    public boolean active(Player player) {
        return main != null && (main.screen == player || aux != null && aux.screen == player);
    }

    boolean running() {
        return main != null;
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
            if (!active(p)) p.sendMessage("중계 중이 아닙니다.");
            else if (main.screen == p) stop();
            else closeAux(true);
            return true;
        }
        if (!eligible(game.match, p.getUniqueId(), FestivalGame.club(p))) {
            p.sendMessage("경기에 참가하지 않은 무소속 계정으로 중계하세요.");
            return true;
        }
        boolean secondary = args.length == 1 && args[0].equals("보조");
        if (secondary && (main == null || main.screen == p)) {
            p.sendMessage("먼저 다른 중계 계정에서 /중계 자동을 실행하세요.");
            return true;
        }
        BroadcastView view = secondary ? aux : main;
        if (view != null && view.screen != p) {
            p.sendMessage("다른 계정에서 사용 중인 중계 화면입니다.");
            return true;
        }
        Player target = null;
        if (args.length == 2 && args[0].equals("고정")) {
            target = BedrockSupport.findOnline(args[1]);
            if (target == null || !live(target) || !p.canSee(target)) {
                p.sendMessage("현재 관전할 수 있는 참가자의 닉네임을 입력하세요.");
                return true;
            }
        } else if (!secondary && (args.length != 1 || !args[0].equals("자동"))) {
            p.sendMessage("/중계 자동 · /중계 보조 · /중계 고정 <닉네임> · /중계 종료");
            return true;
        }

        if (view == null) {
            if (p.isDead() || p.isInsideVehicle()) {
                p.sendMessage("부활하거나 탈것에서 내린 뒤 중계하세요.");
                return true;
            }
            GameMode previous = p.getGameMode();
            p.setGameMode(GameMode.SPECTATOR);
            if (p.getGameMode() != GameMode.SPECTATOR) {
                p.sendMessage("관전 모드로 전환할 수 없습니다.");
                return true;
            }
            view = new BroadcastView(game, p, previous);
            if (secondary) aux = view;
            else {
                main = view;
                director = new BroadcastDirector();
            }
            p.getPersistentDataContainer().set(returnToSchool, PersistentDataType.BOOLEAN, true);
            game.cancelRecall(p);
            p.closeInventory();
        }
        if (!secondary) director.pin(target == null ? null : target.getUniqueId());
        tick();
        return true;
    }

    void fight(UUID attacker, UUID victim) {
        if (main == null || director.fixed()) return;
        director.fight(attacker, victim, System.currentTimeMillis());
        dirty = true;
    }

    void strike(UUID attacker, String base) {
        if (main == null || director.fixed()) return;
        director.strike(attacker, base, game.match.hp(base) == 0, System.currentTimeMillis());
        dirty = true;
    }

    void teleporting(Player player, Location from, Location to) {
        main.teleporting(player, from, to);
        if (aux != null) aux.teleporting(player, from, to);
    }

    void tracked(Player viewer, Player target) {
        (main.screen == viewer ? main : aux).tracked(target);
    }

    void unavailable(Player p) {
        if (main == null) return;
        if (main.screen == p) {
            closeAux(true);
            main.close();
            main = null;
            director = null;
        } else if (aux != null && aux.screen == p) closeAux(false);
        else if (game.match.playing(p.getUniqueId())) {
            director.unavailable(p.getUniqueId(), System.currentTimeMillis());
            dirty = true;
        }
    }

    public void tick() {
        dirty = false;
        if (main == null) return;
        if (!main.valid()) {
            stop();
            return;
        }
        if (aux != null && !aux.valid()) closeAux(true);
        long now = System.currentTimeMillis();
        BroadcastDirector.Shot first;
        BroadcastDirector.Shot second = null;
        boolean pov = false;
        if (game.match.phase() == FestivalMatch.Phase.FINISHED) {
            first = new BroadcastDirector.Shot(null, null, game.match.winners().getFirst());
        } else {
            var players = Bukkit.getOnlinePlayers().stream().filter(this::live)
                    .filter(p -> main.screen.canSee(p) && (aux == null || aux.screen.canSee(p)))
                    .map(Player::getUniqueId).toList();
            first = director.choose(players, now, aux != null);
            second = director.second();
            pov = director.firstPerson(now);
        }
        if (second == null || !main.showing(first) || !aux.showing(second)) pair = null;
        paired = false;

        String left = main.update(first, pov, director, now);
        boolean packed = game.plugin.itemPacks().loaded(main.screen);
        Component caption = BroadcastCaption.render(left, packed);
        if (aux != null) {
            String right = aux.update(second == null ? first : second, second == null && pov, director, now);
            Component other = BroadcastCaption.render(right, game.plugin.itemPacks().loaded(aux.screen));
            // 두 계정의 시점이 모두 붙은 뒤에만 해당 장면의 프레임을 합성한다.
            if (second != null && main.ready() && aux.ready()) {
                if (pair == null) pair = UUID.randomUUID();
                paired = true;
                caption = caption.insertion("ishsrpg:left:" + pair + ":" + BroadcastCaption.label(right, packed));
                other = other.insertion("ishsrpg:right:" + pair);
            } else pair = null;
            aux.caption(other);
        }
        main.caption(caption);
    }

    public void frame() {
        // 같은 틱의 여러 타격을 모아서 한 번만 선택한다.
        if (dirty) tick();
        if (main == null) return;
        boolean split = aux != null && director.second() != null && game.match.running();
        main.frame(split);
        if (aux != null) aux.frame(split);
        if (split && paired != (main.ready() && aux.ready())) dirty = true;
    }

    private void closeAux(boolean sendHome) {
        if (aux == null) return;
        BroadcastView old = aux;
        aux = null;
        pair = null;
        paired = false;
        dirty = true;
        close(old, sendHome);
    }

    private void close(BroadcastView view, boolean sendHome) {
        view.close();
        Player p = view.screen;
        if (sendHome && p.isOnline() && !p.isDead())
            restore(p, p.hasPermission(PERMISSION) ? view.previous : MapConfig.authGameModeAfter);
    }

    public void stop() {
        if (main == null) return;
        closeAux(true);
        BroadcastView old = main;
        main = null;
        director = null;
        close(old, true);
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
