package kr.ishs.raibit.ishsMinecraftRpg.festival;

import com.destroystokyo.paper.profile.ProfileProperty;

import io.papermc.paper.datacomponent.item.ResolvableProfile;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcConfig;
import kr.ishs.raibit.ishsMinecraftRpg.npc.NpcManager;

import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.*;

/**
 * The running {@link Lure} scenes, one per team and quest. Each team sees its own copy of the NPC
 * walk away and its own reward on the desk; for every other team the NPC never moves. Nothing here
 * is saved: what a team has paid for lives in {@link SchoolSupply}, so a scene cut short by a restart
 * or a reload can be started again for free.
 */
final class LureScene {
    private static final int PERIOD = 2;

    private final class Running {
        final SchoolQuests.Offer offer;
        final String team;
        final NpcConfig.Npc npc;
        final List<Vector> route;
        final double length;
        final long startedAt = System.currentTimeMillis();
        long endsAt;
        boolean arrived, returning, taken;
        Vector at;
        Mannequin body;
        ItemDisplay reward;
        /** Who has the real NPC hidden, so exactly they get it back. */
        final Set<UUID> hidden = new HashSet<>();

        Running(SchoolQuests.Offer offer, String team, NpcConfig.Npc npc) {
            this.offer = offer;
            this.team = team;
            this.npc = npc;
            at = new Vector(npc.x, npc.y, npc.z);
            route = offer.lure().route(at);
            length = Lure.length(route);
            endsAt = startedAt + offer.lure().awaySeconds() * 1000L;
        }
    }

    private final FestivalGame game;
    private final Map<String, Running> running = new LinkedHashMap<>();
    private BukkitTask task;
    private int ticks;

    LureScene(FestivalGame game) {
        this.game = game;
    }

    private static String key(String team, SchoolQuests.Offer offer) {
        return team + "/" + offer.result();
    }

    boolean active(String team, SchoolQuests.Offer offer) {
        return running.containsKey(key(team, offer));
    }

    /** Whether the team's NPC is far enough from the desk to take the reward unseen. */
    boolean unguarded(String team, SchoolQuests.Offer offer) {
        Running r = running.get(key(team, offer));
        return r != null && r.at.distance(Lure.center(offer.lure().desk())) > Lure.SAFE_DISTANCE;
    }

    void start(String team, SchoolQuests.Offer offer) {
        NpcConfig.Npc npc = NpcConfig.all().get(offer.station());
        if (npc == null || active(team, offer)) return;
        running.put(key(team, offer), new Running(offer, team, npc));
        tell(team, offer.lure().leaves(), Sound.BLOCK_BREWING_STAND_BREW);
        if (task == null) {
            ticks = 0;
            task = Bukkit.getScheduler().runTaskTimer(game.plugin, this::tick, 1L, PERIOD);
        }
    }

    /** The reward is gone from the desk: the NPC turns back right away. */
    void taken(String team, SchoolQuests.Offer offer) {
        Running r = running.get(key(team, offer));
        if (r == null) return;
        r.taken = true;
        r.returning = true;
        if (r.reward != null) r.reward.remove();
        double walked = Lure.walked(seconds(System.currentTimeMillis() - r.startedAt), seconds(r.endsAt - System.currentTimeMillis()), r.length);
        r.endsAt = System.currentTimeMillis() + (long) (walked / Lure.SPEED * 1000);
    }

    /** Ends every scene at once: a new round, a settings reload or the plugin turning off. */
    void clear() {
        for (Running r : List.copyOf(running.values())) remove(r);
        running.clear();
        if (task != null) task.cancel();
        task = null;
    }

    void tell(String team, String line, Sound sound) {
        for (Player q : members(team)) {
            q.sendMessage(Messages.color(line));
            q.playSound(q.getLocation(), sound, 1f, 1f);
        }
    }

    private List<Player> members(String team) {
        List<Player> out = new ArrayList<>();
        for (Player q : Bukkit.getOnlinePlayers()) if (team.equals(game.match.team(q.getUniqueId()))) out.add(q);
        return out;
    }

    private static double seconds(long millis) {
        return millis / 1000.0;
    }

    private void tick() {
        long now = System.currentTimeMillis();
        boolean slow = ticks++ % 5 == 0;
        for (Running r : List.copyOf(running.values())) {
            if (!game.match.running() || now >= r.endsAt) {
                running.remove(key(r.team, r.offer));
                remove(r);
                if (game.match.running() && !r.taken)
                    tell(r.team, "&7선생님이 자리로 돌아왔습니다. 냄비를 다시 누르면 재료 없이 한 번 더 유인할 수 있습니다.", Sound.BLOCK_WOODEN_DOOR_CLOSE);
                continue;
            }
            move(r, now);
            if (slow) show(r);
        }
        if (running.isEmpty()) clear();
    }

    private void move(Running r, long now) {
        Lure lure = r.offer.lure();
        double elapsed = seconds(now - r.startedAt), left = seconds(r.endsAt - now);
        Vector next = Lure.along(r.route, Lure.walked(elapsed, left, r.length));
        if (!r.arrived && !r.returning && elapsed * Lure.SPEED >= r.length) {
            r.arrived = true;
            tell(r.team, lure.arrives(), Sound.ENTITY_VILLAGER_AMBIENT);
        }
        if (!r.returning && left * Lure.SPEED <= r.length) {
            r.returning = true;
            tell(r.team, lure.returns(), Sound.BLOCK_NOTE_BLOCK_PLING);
        }
        Vector facing = next.clone().subtract(r.at);
        if (facing.lengthSquared() < 1e-6) facing = Lure.center(lure.pot()).subtract(next);
        r.at = next;
        Location at = next.toLocation(FestivalGame.mainWorld());
        if (facing.setY(0).lengthSquared() > 1e-6) at.setDirection(facing);
        if (!at.isChunkLoaded()) {
            if (r.body != null) r.body.remove();
            r.body = null;
        } else if (r.body == null || !r.body.isValid()) r.body = body(r, at);
        else {
            r.body.teleport(at);
            r.body.setBodyYaw(at.getYaw());
        }
    }

    /** Twice a second: who sees what, for team members who joined or whose NPC was sent again. */
    private void show(Running r) {
        Location desk = r.offer.lure().desk().center(FestivalGame.mainWorld()).add(0, 1.4, 0);
        if (!r.taken && desk.isChunkLoaded() && (r.reward == null || !r.reward.isValid()))
            r.reward =
                    desk.getWorld().spawn(desk, ItemDisplay.class, d -> {
                        d.setPersistent(false);
                        d.setVisibleByDefault(false);
                        d.setBillboard(Display.Billboard.VERTICAL);
                        d.setItemStack(CustomItems.create(r.offer.result()));
                    });
        Entity real = NpcManager.entity(r.npc.key);
        Location steam = r.offer.lure().pot().center(FestivalGame.mainWorld()).add(0, 1.1, 0);
        for (Player q : members(r.team)) {
            if (r.body != null) q.showEntity(game.plugin, r.body);
            if (r.reward != null && r.reward.isValid()) q.showEntity(game.plugin, r.reward);
            if (real != null) {
                q.hideEntity(game.plugin, real);
                r.hidden.add(q.getUniqueId());
            }
            if (FestivalGame.isMain(q.getWorld())) q.spawnParticle(Particle.CAMPFIRE_COSY_SMOKE, steam, 2, .15, .05, .15, .005);
        }
    }

    private void remove(Running r) {
        if (r.body != null) r.body.remove();
        if (r.reward != null) r.reward.remove();
        Entity real = NpcManager.entity(r.npc.key);
        for (UUID id : r.hidden) {
            Player q = Bukkit.getPlayer(id);
            if (q != null && real != null) q.showEntity(game.plugin, real);
        }
    }

    private static Mannequin body(Running r, Location at) {
        return at.getWorld().spawn(at, Mannequin.class, m -> {
            m.setPersistent(false);
            m.setVisibleByDefault(false);
            m.setInvulnerable(true);
            m.setImmovable(true);
            m.setGravity(false);
            m.setSilent(true);
            m.setCollidable(false);
            m.setDescription(null);
            m.customName(LegacyComponentSerializer.legacySection().deserialize(Messages.color(r.npc.name)));
            m.setCustomNameVisible(true);
            if (r.npc.hasCustomSkin())
                m.setProfile(ResolvableProfile.resolvableProfile()
                        .addProperty(new ProfileProperty("textures", r.npc.skinTexture, r.npc.skinSignature)).build());
            else if (!r.npc.skin.isEmpty()) m.setProfile(ResolvableProfile.resolvableProfile().name(r.npc.skin).build());
        });
    }
}
