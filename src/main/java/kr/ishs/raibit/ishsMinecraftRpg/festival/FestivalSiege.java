package kr.ishs.raibit.ishsMinecraftRpg.festival;

import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItems;

import net.kyori.adventure.bossbar.BossBar;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;

import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.*;
import org.bukkit.entity.minecart.RideableMinecart;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityPortalEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.vehicle.*;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

import java.time.Duration;
import java.util.*;

/** Club special item effects, base repair, hit alerts and the live base health bars. */
public final class FestivalSiege implements Listener {
    private static final Map<String, BossBar.Color> COLORS =
            Map.of(
                    "WIN", BossBar.Color.RED,
                    "QUASAR", BossBar.Color.PURPLE,
                    "TNT", BossBar.Color.YELLOW,
                    "PLUTONIUM", BossBar.Color.WHITE,
                    "LOGIC", BossBar.Color.BLUE,
                    "LOTTOL", BossBar.Color.GREEN);
    static final Map<String, NamedTextColor> TEXT =
            Map.of(
                    "WIN", NamedTextColor.RED,
                    "QUASAR", NamedTextColor.LIGHT_PURPLE,
                    "TNT", NamedTextColor.YELLOW,
                    "PLUTONIUM", NamedTextColor.WHITE,
                    "LOGIC", NamedTextColor.AQUA,
                    "LOTTOL", NamedTextColor.GREEN);
    /** A club's color; white for a club that has no base. */
    public static NamedTextColor color(String team) {
        return TEXT.getOrDefault(team, NamedTextColor.WHITE);
    }

    private static final long ALERT_GAP = 2_000L;
    /** How long after the last attack defenders' screens stay red; longer than the usual hit cooldown. */
    private static final long ALARM_TIME = 5_000L;
    /** How long after the last attack the health bar stays over the beacon. */
    private static final long BAR_TIME = 10_000L;
    /** How long the bar shows the damage of the last hit. */
    private static final long DAMAGE_TIME = 2_000L;
    /** Carts launched closer than this would land before defenders could react. */
    static final double MIN_CART_DISTANCE = 10;

    private final FestivalGame game;
    private final FestivalMatch match;
    private final SiegeGuard guard = new SiegeGuard();
    private final SiegeBar coreBars = new SiegeBar();
    private final Random random = new Random();
    /** Marks charges and carts with the team whose base they are heading for. */
    private final NamespacedKey device;
    private final Map<String, BossBar> bars = new LinkedHashMap<>();
    private final Map<String, Float> lastProgress = new HashMap<>();
    private final BossBar spectators;
    private float lastSpectatorProgress = -1f;
    private Component lastTitle;
    private final Map<UUID, BossBar> shown = new HashMap<>();
    private final Map<String, Long> lastAlert = new HashMap<>();
    /** Charges and carts in the world, removed if the plugin is disabled. */
    private final Set<Entity> devices = new HashSet<>();
    /** Active siege timers cancelled on round reset or plugin disable. */
    private final Set<BukkitRunnable> tasks = new HashSet<>();
    /** Armed charges per chunk; the chunk stays loaded while any of them is armed. */
    private final Map<Chunk, Integer> held = new HashMap<>();

    FestivalSiege(FestivalGame game) {
        this.game = game;
        this.match = game.match;
        device = new NamespacedKey(game.plugin, "festival_siege_device");
        for (String team : FestivalMatch.TEAMS)
            bars.put(
                    team,
                    BossBar.bossBar(
                            Component.empty(), 1f, COLORS.get(team), BossBar.Overlay.NOTCHED_10));
        spectators =
                BossBar.bossBar(Component.empty(), 1f, BossBar.Color.WHITE, BossBar.Overlay.PROGRESS);
    }

    private FestivalSettings settings() {
        return game.settings();
    }

    /** Base health of the running round; reloading core-health only affects the next round. */
    private int max() {
        return match.maxHealth(settings().health);
    }

    private Location core(String team) {
        return settings().bases.get(team).core().center(FestivalGame.mainWorld()).add(0, .5, 0);
    }

    // ---------------------------------------------------------------- entry points

    /** Right-click on a base's beacon: repair your own, or use the held item on an enemy's. */
    void useOnCore(Player p, String target, ItemStack item) {
        if (!game.playing(p)) return;
        String own = match.team(p.getUniqueId());
        if (target.equals(own)) {
            repair(p, own);
            return;
        }
        String id = CustomItems.getId(item);
        if (id != null && settings().legendary.contains(id)) {
            use(p, own, target, settings().siege.get(id), true);
            return;
        }
        SiegeAbility ability = ability(own, id);
        if (ability == null) {
            p.sendMessage("자기 동아리의 특수 아이템 또는 전설 아이템을 들고 적 거점을 우클릭하세요. 자기 거점을 우클릭하면 수리합니다.");
            return;
        }
        use(p, own, target, ability, false);
    }

    /**
     * Right-click away from a beacon: long-range items aim at an enemy base. Returns whether the click
     * was a long-range use, so other clicks (doors, chests) still work while holding a club item.
     */
    boolean useAimed(Player p, ItemStack item) {
        if (!game.playing(p) || !FestivalGame.isMain(p.getWorld())) return false;
        String own = match.team(p.getUniqueId());
        SiegeAbility ability = ability(own, CustomItems.getId(item));
        if (ability == null) return false;
        if (ability.type() == SiegeAbility.Type.THROW) {
            Block b = p.getTargetBlockExact((int) Math.ceil(ability.radius()), FluidCollisionMode.NEVER);
            String target = b == null || b.getType() != Material.BEACON ? null : settings().coreAt(b);
            if (target == null || target.equals(own)) {
                p.sendMessage((int) ability.radius() + "칸 안의 적 거점 신호기를 바라보고 우클릭하세요.");
                return true;
            }
            if (use(p, own, target, ability, false)) line(p.getEyeLocation(), core(target), Particle.CRIT);
            return true;
        }
        if (ability.type() == SiegeAbility.Type.CART) {
            String target = aimedBase(p, own, ability.radius());
            if (target == null) {
                p.sendMessage((int) ability.radius() + "칸 안의 적 거점 쪽을 바라보고 우클릭하세요.");
                return true;
            }
            use(p, own, target, ability, false);
            return true;
        }
        return false;
    }

    private SiegeAbility ability(String own, String id) {
        if (own == null || id == null || !own.equals(settings().weapons.get(id))) return null;
        return settings().siege.get(id);
    }

    private String aimedBase(Player p, String own, double range) {
        Location eye = p.getEyeLocation();
        Vector look = eye.getDirection();
        String best = null;
        double bestAngle = Math.toRadians(25);
        for (String team : FestivalMatch.TEAMS) {
            if (team.equals(own) || match.hp(team) <= 0) continue;
            Vector to = core(team).toVector().subtract(eye.toVector());
            if (to.length() > range || to.lengthSquared() < 1e-6) continue;
            double angle = look.angle(to);
            if (angle < bestAngle) {
                bestAngle = angle;
                best = team;
            }
        }
        return best;
    }

    // ---------------------------------------------------------------- abilities

    /** A legendary item ignores the base's hit cooldown and does not start one. */
    private boolean use(Player p, String own, String target, SiegeAbility ability, boolean legendary) {
        if (game.atSchool(p.getLocation())) {
            p.sendMessage("학교 안에서는 특수 아이템으로 공격할 수 없습니다.");
            return false;
        }
        if (match.hp(target) <= 0) {
            p.sendMessage(target + " 거점은 이미 정복되었습니다.");
            return false;
        }
        long now = System.currentTimeMillis();
        long wait = legendary ? 0 : guard.hitWait(target, now);
        if (wait > 0) {
            p.sendMessage(target + " 거점이 방어 태세입니다. " + seconds(wait) + "초 뒤 다시 공격하세요.");
            return false;
        }
        UUID id = p.getUniqueId();
        Location core = core(target);
        World world = core.getWorld();
        boolean used =
                switch (ability.type()) {
                    case DAMAGE, THROW, PERCENT, SWARM -> {
                        int allies = ability.type() == SiegeAbility.Type.SWARM
                                ? nearby(core, ability.radius(), own).size()
                                : 0;
                        int damage = ability.roll(match.hp(target), allies, random);
                        if (ability.type() == SiegeAbility.Type.SWARM)
                            p.sendMessage("근처의 " + own + " 부원 " + allies + "명이 힘을 모았습니다.");
                        yield strike(id, own, target, damage, 0);
                    }
                    case GAMBLE -> {
                        int damage = ability.roll(match.hp(target), 0, random);
                        if (damage > 0) yield strike(id, own, target, damage, 0);
                        p.sendMessage("꽝! 로지노는 언제나 하우스가 이깁니다.");
                        p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 1f, .5f);
                        yield true;
                    }
                    case DRAIN -> {
                        boolean wet = guard.locked(own, now);
                        if (wet) p.sendMessage("우리 거점이 빗물에 젖어 있어 피펫으로 회복할 수 없습니다.");
                        yield strike(id, own, target, ability.damage(), wet ? 0 : ability.heal());
                    }
                    case PULL -> {
                        if (!strike(id, own, target, ability.damage(), 0)) yield false;
                        world.spawnParticle(Particle.PORTAL, core, 200, 2, 1, 2, 1);
                        world.playSound(core, Sound.ENTITY_ENDERMAN_TELEPORT, 1.5f, .5f);
                        for (Player q : within(core, ability.radius())) {
                            if (!game.canHarm(p, q) || q == p) continue;
                            Vector pull = core.toVector().subtract(q.getLocation().toVector()).setY(0);
                            double distance = pull.length();
                            if (distance < 1e-3) continue;
                            // Scaled by distance so players next to the core are not flung off the island.
                            q.setVelocity(pull.multiply(Math.min(1.1, distance * .12) / distance).setY(.35));
                            game.combat(id, q);
                        }
                        yield true;
                    }
                    case REVEAL -> {
                        if (!strike(id, own, target, ability.damage(), 0)) yield false;
                        int ticks = ability.seconds() * 20;
                        int found = 0;
                        for (Player q : nearby(core, ability.radius(), target)) {
                            if (game.atSchool(q.getLocation())) continue;
                            q.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, ticks, 0));
                            found++;
                        }
                        p.sendMessage(target + " 수비 " + found + "명의 위치가 " + ability.seconds() + "초간 드러납니다.");
                        yield true;
                    }
                    case LOCK -> {
                        if (ability.damage() > 0 && !strike(id, own, target, ability.damage(), 0))
                            yield false;
                        if (ability.damage() == 0) threaten(target, own);
                        if (match.hp(target) <= 0) yield true;
                        guard.lock(target, now, ability.seconds() * 1000L);
                        world.spawnParticle(Particle.SPLASH, core, 120, 1.5, 1, 1.5, 0);
                        world.playSound(core, Sound.ITEM_BUCKET_EMPTY, 1.5f, 1f);
                        tell(target, target + " 거점이 빗물에 젖었습니다! " + ability.seconds() + "초간 수리할 수 없고 방어 태세가 풀립니다.");
                        p.sendMessage(target + " 거점의 수리와 방어 태세를 " + ability.seconds() + "초간 막았습니다.");
                        yield true;
                    }
                    case RALLY -> {
                        if (ability.damage() > 0 && !strike(id, own, target, ability.damage(), 0))
                            yield false;
                        int ticks = ability.seconds() * 20;
                        String name = ChatColor.stripColor(p.getInventory().getItemInMainHand().getItemMeta().getDisplayName());
                        for (Player q : nearby(p.getLocation(), ability.radius(), own)) {
                            q.addPotionEffect(new PotionEffect(PotionEffectType.STRENGTH, ticks, 0));
                            q.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, ticks, 0));
                            q.sendMessage(name + "의 기운! " + ability.seconds() + "초간 힘과 신속이 붙습니다.");
                        }
                        p.getWorld().playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 1f, 1.2f);
                        yield true;
                    }
                    case CORRODE -> {
                        corrode(id, own, target, ability);
                        yield true;
                    }
                    case CHARGE -> plantCharge(id, own, target, ability);
                    case CART -> {
                        Vector flat = core.toVector().subtract(p.getLocation().toVector()).setY(0);
                        if (flat.length() < MIN_CART_DISTANCE) {
                            p.sendMessage("자율주행 자동차는 적 거점에서 " + (int) MIN_CART_DISTANCE + "칸 이상 떨어져서 출발시키세요.");
                            yield false;
                        }
                        yield launchCart(p, own, target, ability);
                    }
                };
        if (!used) return false;
        if (!legendary) guard.hit(target, now, settings().hitCooldownSeconds * 1000L);
        consume(p);
        return true;
    }

    /** Applies damage to a base and reports it. Delayed effects call this after the attacker left. */
    private boolean strike(UUID attacker, String own, String target, int damage, int heal) {
        int before = match.hp(target);
        int ownBefore = match.hp(own);
        if (!match.attack(attacker, target, damage, heal, max())) return false;

        int dealt = before - match.hp(target);
        if (dealt > 0) game.broadcast.strike(attacker, target);
        int healed = match.hp(own) - ownBefore;
        Player online = Bukkit.getPlayer(attacker);
        if (dealt > 0) game.tutorial.hit(attacker, online);
        guard.attacked(target, System.currentTimeMillis(), dealt);
        refresh();
        if (match.hp(target) == 0) {
            Bukkit.broadcastMessage(
                    own + " 동아리가 " + target + " 거점을 정복했습니다! 생존한 팀원에게 마지막 목숨이 남습니다.");
            Title title =
                    Title.title(
                            Component.text(target + " 거점 함락", NamedTextColor.GOLD),
                            Component.text(own + " 동아리의 정복", TEXT.get(own)),
                            Title.Times.times(Duration.ofMillis(200), Duration.ofSeconds(3), Duration.ofMillis(500)));
            for (Player q : Bukkit.getOnlinePlayers()) q.showTitle(title);
            game.announceWinner();
            return true;
        }
        if (online != null)
            online.sendMessage(
                    target + " 거점 -" + dealt + " (남은 체력 " + match.hp(target) + ")"
                            + (healed > 0 ? " · 우리 거점 +" + healed : ""));
        if (healed > 0) tell(own, "피펫으로 빼 온 체력으로 우리 거점이 " + healed + " 회복했습니다. (" + match.hp(own) + ")");
        alert(target, own, dealt);
        return true;
    }

    private void corrode(UUID attacker, String own, String target, SiegeAbility ability) {
        tell(target, own + " 동아리의 녹물포션이 거점을 부식시킵니다! " + ability.seconds() + "초 동안 피해를 입습니다.");
        final int round = match.round();
        BukkitRunnable task = new BukkitRunnable() {
            int left = ability.seconds();

            @Override
            public void cancel() {
                tasks.remove(this);
                super.cancel();
            }

            @Override
            public void run() {
                if (left-- <= 0 || match.round() != round || !match.running() || match.hp(target) <= 0
                        || !strike(attacker, own, target, ability.damage(), 0)) {
                    cancel();
                    return;
                }
                Location core = core(target);
                core.getWorld().spawnParticle(Particle.DRIPPING_LAVA, core, 20, .6, .6, .6, 0);
                core.getWorld().playSound(core, Sound.BLOCK_LAVA_EXTINGUISH, .6f, 1.4f);
            }
        };
        tasks.add(task);
        task.runTaskTimer(game.plugin, 20L, 20L);
    }

    private boolean plantCharge(UUID attacker, String own, String target, SiegeAbility ability) {
        Location at = core(target).add(0, .5, 0);
        World world = at.getWorld();
        ArmorStand charge =
                world.spawn(
                        at,
                        ArmorStand.class,
                        stand -> {
                            stand.setSmall(true);
                            stand.setGravity(false);
                            stand.setPersistent(false);
                            stand.setDisabledSlots(EquipmentSlot.values());
                            stand.getEquipment().setHelmet(new ItemStack(Material.TNT));
                            stand.setCustomNameVisible(true);
                            stand.customName(Component.text("시한 화약 " + ability.seconds(), NamedTextColor.RED));
                            stand.getPersistentDataContainer().set(device, PersistentDataType.STRING, target);
                        });
        if (!charge.isValid()) return false;
        devices.add(charge);
        Chunk chunk = at.getChunk();
        hold(chunk);
        world.playSound(at, Sound.ENTITY_TNT_PRIMED, 1.5f, 1f);
        tell(target, own + " 동아리가 거점에 시한 화약을 설치했습니다! " + ability.seconds() + "초 안에 때려서 해체하세요.");
        threaten(target, own);
        final int round = match.round();
        BukkitRunnable task = new BukkitRunnable() {
            int left = ability.seconds();

            @Override
            public void cancel() {
                tasks.remove(this);
                super.cancel();
            }

            @Override
            public void run() {
                // The chunk ticket keeps the charge loaded, so a missing charge was defused or removed.
                if (!charge.isValid() || match.round() != round || !match.running() || match.hp(target) <= 0) {
                    discard(charge);
                    release(chunk);
                    cancel();
                    return;
                }
                guard.attacked(target, System.currentTimeMillis(), 0);
                if (--left > 0) {
                    charge.customName(Component.text("시한 화약 " + left, NamedTextColor.RED));
                    world.playSound(at, Sound.BLOCK_NOTE_BLOCK_HAT, 1f, 2f);
                    return;
                }
                boom(at);
                discard(charge);
                release(chunk);
                cancel();
                strike(attacker, own, target, ability.damage(), 0);
            }
        };
        tasks.add(task);
        task.runTaskTimer(game.plugin, 20L, 20L);
        return true;
    }

    private boolean launchCart(Player p, String own, String target, SiegeAbility ability) {
        UUID attacker = p.getUniqueId();
        Location goal = core(target);
        Vector ahead = p.getLocation().getDirection().setY(0);
        if (ahead.lengthSquared() > 1e-6) ahead.normalize().multiply(1.5);
        Location start = p.getLocation().add(ahead).add(0, .5, 0);
        // Start at core height at the lowest, so every cart crosses the last 10 blocks in view.
        if (start.getY() < goal.getY()) start.setY(goal.getY());
        World world = start.getWorld();
        RideableMinecart cart =
                world.spawn(
                        start,
                        RideableMinecart.class,
                        c -> {
                            c.setGravity(false);
                            c.setPersistent(false);
                            c.setSlowWhenEmpty(false);
                            c.setCustomNameVisible(true);
                            c.customName(Component.text("자율주행 자동차", NamedTextColor.GRAY));
                            c.getPersistentDataContainer().set(device, PersistentDataType.STRING, target);
                        });
        if (!cart.isValid()) return false;
        devices.add(cart);
        double step = ability.speed() / 20.0;
        int limit = (int) Math.ceil(start.distance(goal) / step) + 40;
        tell(target, own + " 동아리의 자율주행 자동차가 거점으로 달려옵니다! 때려서 멈추세요.");
        threaten(target, own);
        p.sendMessage("자율주행 자동차가 " + target + " 거점으로 출발했습니다.");
        final int round = match.round();
        BukkitRunnable task = new BukkitRunnable() {
            int ticks;

            @Override
            public void cancel() {
                tasks.remove(this);
                super.cancel();
            }

            @Override
            public void run() {
                if (!cart.isValid() || !FestivalGame.isMain(cart.getWorld())
                        || match.round() != round || !match.running() || match.hp(target) <= 0 || ++ticks > limit) {
                    discard(cart);
                    cancel();
                    return;
                }
                guard.attacked(target, System.currentTimeMillis(), 0);
                Location now = cart.getLocation();
                Vector to = goal.toVector().subtract(now.toVector());
                double distance = to.length();
                if (distance <= 1.2) {
                    boom(now);
                    discard(cart);
                    cancel();
                    strike(attacker, own, target, ability.damage(), 0);
                    return;
                }
                Location next = now.clone().add(to.normalize().multiply(Math.min(step, distance)));
                // Never below the beacon's middle, so the cart cannot tunnel up through the island
                // where defenders standing at the core could not reach it.
                if (next.getY() < goal.getY()) next.setY(goal.getY());
                next.setDirection(to);
                cart.setVelocity(new Vector());
                cart.teleport(next);
                if (ticks % 10 == 0) world.playSound(next, Sound.ENTITY_MINECART_RIDING, .6f, 1.5f);
            }
        };
        tasks.add(task);
        task.runTaskTimer(game.plugin, 1L, 1L);
        return true;
    }

    private void discard(Entity thing) {
        thing.remove();
        devices.remove(thing);
    }

    /** Keeps a chunk ticking with nobody nearby; every call needs a matching {@link #release}. */
    void hold(Chunk chunk) {
        if (held.merge(chunk, 1, Integer::sum) == 1) chunk.addPluginChunkTicket(game.plugin);
    }

    void release(Chunk chunk) {
        Integer left = held.computeIfPresent(chunk, (c, n) -> n > 1 ? n - 1 : null);
        if (left == null) chunk.removePluginChunkTicket(game.plugin);
    }

    private void boom(Location at) {
        at.getWorld().spawnParticle(Particle.EXPLOSION_EMITTER, at, 1);
        at.getWorld().playSound(at, Sound.ENTITY_GENERIC_EXPLODE, 2f, 1f);
    }

    // ---------------------------------------------------------------- defence

    private void repair(Player p, String own) {
        var s = settings();
        long now = System.currentTimeMillis();
        if (s.repairAmount <= 0) {
            p.sendMessage("이번 경기에서는 거점을 수리할 수 없습니다.");
            return;
        }
        if (match.hp(own) >= max()) {
            p.sendMessage("거점 체력이 가득합니다.");
            return;
        }
        if (guard.locked(own, now)) {
            p.sendMessage("거점이 빗물에 젖어 " + seconds(guard.lockLeft(own, now)) + "초간 수리할 수 없습니다.");
            return;
        }
        long wait = guard.repairWait(own, now);
        if (wait > 0) {
            p.sendMessage("거점은 " + seconds(wait) + "초 뒤 다시 수리할 수 있습니다.");
            return;
        }
        var inventory = p.getInventory();
        for (var cost : s.repairCost.entrySet())
            if (!inventory.containsAtLeast(new ItemStack(cost.getKey()), cost.getValue())) {
                p.sendMessage("수리 재료가 부족합니다: " + costText(s.repairCost));
                return;
            }
        if (!match.repair(p.getUniqueId(), s.repairAmount, max())) return;
        s.repairCost.forEach((material, n) -> inventory.removeItem(new ItemStack(material, n)));
        guard.repaired(own, now, s.repairCooldownSeconds * 1000L);
        Location core = core(own);
        core.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, core, 30, .8, .8, .8, 0);
        core.getWorld().playSound(core, Sound.BLOCK_ANVIL_USE, 1f, 1.4f);
        tell(own, p.getName() + "님이 거점을 수리했습니다. (체력 " + match.hp(own) + ")");
        refresh();
    }

    private static String costText(Map<Material, Integer> cost) {
        StringJoiner text = new StringJoiner(", ");
        cost.forEach((m, n) -> text.add(m.name() + " " + n + "개"));
        return text.toString();
    }

    boolean isDevice(Entity entity) {
        return siegeDevice(entity);
    }

    private boolean siegeDevice(Entity entity) {
        return FestivalGame.isMain(entity.getWorld())
                && entity.getPersistentDataContainer().has(device);
    }

    /** Breaking a charge or cart: its target team's players defuse it; nobody else can damage it. */
    private boolean defuse(Entity thing, Entity by) {
        String target = thing.getPersistentDataContainer().get(device, PersistentDataType.STRING);
        if (target == null) return false;
        Player p = by instanceof Player q ? q
                : by instanceof Projectile shot && shot.getShooter() instanceof Player q ? q
                : null;
        if (p != null && game.playing(p) && target.equals(match.team(p.getUniqueId()))) {
            thing.getWorld().playSound(thing.getLocation(), Sound.BLOCK_FIRE_EXTINGUISH, 1f, 1f);
            discard(thing);
            tell(target, p.getName() + "님이 " + (thing instanceof Minecart ? "자율주행 자동차를 멈췄습니다." : "시한 화약을 해체했습니다."));
        }
        return true;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void deviceDamaged(EntityDamageEvent e) {
        if (!siegeDevice(e.getEntity())) return;
        e.setCancelled(true);
        if (e instanceof EntityDamageByEntityEvent hit) defuse(e.getEntity(), hit.getDamager());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void cartDamaged(VehicleDamageEvent e) {
        if (!siegeDevice(e.getVehicle())) return;
        e.setCancelled(true);
        defuse(e.getVehicle(), e.getAttacker());
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void cartDestroyed(VehicleDestroyEvent e) {
        if (siegeDevice(e.getVehicle())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void cartEntered(VehicleEnterEvent e) {
        if (siegeDevice(e.getVehicle())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void cartBumped(VehicleEntityCollisionEvent e) {
        if (!siegeDevice(e.getVehicle())) return;
        e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void chargeTouched(PlayerArmorStandManipulateEvent e) {
        if (siegeDevice(e.getRightClicked())) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void devicePortal(EntityPortalEvent e) {
        if (siegeDevice(e.getEntity())) e.setCancelled(true);
    }

    // ---------------------------------------------------------------- alerts and boss bar

    /** Players within a true sphere of {@code radius}; Paper's nearby query is a box. */
    private List<Player> within(Location at, double radius) {
        List<Player> result = new ArrayList<>();
        for (Player q : at.getWorld().getPlayers())
            if (q.getLocation().distanceSquared(at) <= radius * radius) result.add(q);
        return result;
    }

    private List<Player> nearby(Location at, double radius, String team) {
        List<Player> result = new ArrayList<>();
        for (Player q : within(at, radius))
            if (game.playing(q) && team.equals(match.team(q.getUniqueId()))) result.add(q);
        return result;
    }

    private void tell(String team, String message) {
        for (Player q : Bukkit.getOnlinePlayers())
            if (team.equals(match.team(q.getUniqueId())) && !match.eliminated(q.getUniqueId()))
                q.sendMessage(message);
    }

    /** An attack that has done no damage yet: warns the defenders and shows the base's health bar. */
    private void threaten(String target, String attacker) {
        guard.attacked(target, System.currentTimeMillis(), 0);
        refresh();
        alert(target, attacker, 0);
    }

    /** Whether the player's own standing base is under attack; the edges of their screen turn red. */
    public boolean alarmed(Player p) {
        if (!game.playing(p)) return false;
        String own = match.team(p.getUniqueId());
        return match.hp(own) > 0 && guard.attackedWithin(own, System.currentTimeMillis(), ALARM_TIME);
    }

    /** Title and bell for the defending team, at most once every two seconds per base. */
    private void alert(String target, String attacker, int dealt) {
        long now = System.currentTimeMillis();
        if (lastAlert.getOrDefault(target, 0L) + ALERT_GAP > now) return;
        lastAlert.put(target, now);
        Title title =
                Title.title(
                        Component.text("거점 공격!", NamedTextColor.RED),
                        Component.text(
                                attacker + (dealt > 0 ? " -" + dealt : "") + " · 남은 체력 " + match.hp(target),
                                TEXT.get(attacker)),
                        Title.Times.times(Duration.ZERO, Duration.ofMillis(1500), Duration.ofMillis(400)));
        for (Player q : Bukkit.getOnlinePlayers())
            if (target.equals(match.team(q.getUniqueId())) && !match.eliminated(q.getUniqueId())) {
                q.showTitle(title);
                q.playSound(q.getLocation(), Sound.BLOCK_BELL_USE, 1f, .8f);
            }
    }

    Component healthLine() {
        var line = Component.text();
        boolean first = true;
        for (String team : FestivalMatch.TEAMS) {
            if (!first) line.append(Component.text(" · ", NamedTextColor.DARK_GRAY));
            first = false;
            int hp = match.hp(team);
            line.append(
                    hp > 0
                            ? Component.text(team + " " + hp, TEXT.get(team))
                            : Component.text(team, NamedTextColor.GRAY).decorate(TextDecoration.STRIKETHROUGH));
        }
        if (match.phase() == FestivalMatch.Phase.FINISHED)
            return Component.text("우승 " + match.winner() + "  ", NamedTextColor.GOLD).append(line.build());
        if (match.running() && match.endsAt() > 0) {
            long left = (Math.max(0, match.endsAt() - System.currentTimeMillis()) + 999) / 1000;
            return Component.text(
                            "⏱ " + FestivalGame.clock(left) + "  ",
                            left <= 60 ? NamedTextColor.RED : NamedTextColor.WHITE)
                    .append(line.build());
        }
        return line.build();
    }

    /** Updates the bars and who sees which. Each team sees its own base's health as the bar's fill. */
    public void refresh() {
        boolean show = match.phase() != FestivalMatch.Phase.WAITING;
        if (!show && shown.isEmpty()) return;
        if (show) {
            Component title = healthLine();
            boolean titleChanged = !title.equals(lastTitle);
            float max = max();
            float total = 0;
            for (var entry : bars.entrySet()) {
                String team = entry.getKey();
                BossBar bar = entry.getValue();
                int hp = match.hp(team);
                total += Math.min(hp, max);
                if (titleChanged) bar.name(title);
                float progress = Math.max(0f, Math.min(1f, hp / max));
                Float prevProgress = lastProgress.get(team);
                if (prevProgress == null || Float.compare(prevProgress, progress) != 0) {
                    bar.progress(progress);
                    lastProgress.put(team, progress);
                }
            }
            if (titleChanged) spectators.name(title);
            float specProgress = Math.max(0f, Math.min(1f, total / (max * bars.size())));
            if (Float.compare(lastSpectatorProgress, specProgress) != 0) {
                spectators.progress(specProgress);
                lastSpectatorProgress = specProgress;
            }
            lastTitle = title;
            long now = System.currentTimeMillis();
            for (String team : FestivalMatch.TEAMS)
                if (guard.attackedWithin(team, now, BAR_TIME))
                    coreBars.show(team, core(team), SiegeBar.text(
                            team, TEXT.get(team), match.hp(team), max(), guard.recentDamage(team, now, DAMAGE_TIME)));
                else coreBars.hide(team);
        }
        for (Player p : Bukkit.getOnlinePlayers()) {
            String team = match.team(p.getUniqueId());
            BossBar want = !show ? null : team == null ? spectators : bars.get(team);
            BossBar had = shown.get(p.getUniqueId());
            if (had == want) continue;
            if (had != null) p.hideBossBar(had);
            if (want != null) {
                p.showBossBar(want);
                shown.put(p.getUniqueId(), want);
            } else shown.remove(p.getUniqueId());
        }
    }

    @EventHandler
    public void quit(PlayerQuitEvent e) {
        BossBar had = shown.remove(e.getPlayer().getUniqueId());
        if (had != null) e.getPlayer().hideBossBar(had);
    }

    /** Round reset: remove charges and carts and forget every base's cooldowns and locks. */
    void clear() {
        shutdown();
        guard.clear();
        lastAlert.clear();
    }

    /** Plugin disable: cancel active timers, remove charges and carts still in the world, and take the bars down. */
    public void shutdown() {
        for (BukkitRunnable task : List.copyOf(tasks)) {
            try { task.cancel(); } catch (IllegalStateException ignored) {}
        }
        tasks.clear();
        for (Entity thing : List.copyOf(devices)) thing.remove();
        devices.clear();
        held.keySet().forEach(chunk -> chunk.removePluginChunkTicket(game.plugin));
        held.clear();
        coreBars.clear();
        for (Player p : Bukkit.getOnlinePlayers()) {
            BossBar had = shown.remove(p.getUniqueId());
            if (had != null) p.hideBossBar(had);
        }
        lastTitle = null;
        lastProgress.clear();
        lastSpectatorProgress = -1f;
    }

    private static long seconds(long millis) {
        return (millis + 999) / 1000;
    }

    private static void line(Location from, Location to, Particle particle) {
        Vector step = to.toVector().subtract(from.toVector());
        int n = (int) Math.min(80, Math.ceil(step.length() * 2));
        if (n == 0) return;
        step.multiply(1.0 / n);
        Location at = from.clone();
        for (int i = 0; i < n; i++) from.getWorld().spawnParticle(particle, at.add(step), 1, 0, 0, 0, 0);
    }

    private static void consume(Player p) {
        ItemStack hand = p.getInventory().getItemInMainHand();
        hand.setAmount(hand.getAmount() - 1);
        p.getInventory().setItemInMainHand(hand.getAmount() <= 0 ? null : hand);
    }
}
