package kr.ishs.raibit.ishsMinecraftRpg.item;

import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;

/**
 * 커스텀 아이템 효과 실행기. 어떤 아이템이 어떤 효과를 내는지는 items.yml 의 effects 항목에 정의되어 있고,
 * 이 클래스는 그 정의대로 발동만 한다. (ItemEffect 참고)
 */
public class CustomItemListener implements Listener {

    /** "플레이어ID:아이템ID:효과번호" → 마지막 발동 시각(ms) */
    private static final Map<String, Long> LAST_USED = new HashMap<>();

    /** CRITICAL 효과가 끝나는 시각(ms) */
    private static final Map<UUID, Long> CRITICAL_UNTIL = new HashMap<>();

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!event.getAction().isRightClick()) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == org.bukkit.GameMode.SPECTATOR || !IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class).getAuthManager().isAuthenticated(player)) return;
        ItemStack item = player.getInventory().getItemInMainHand();
        String id = CustomItems.getId(item);
        if (id == null) return;
        // 학교 의뢰 블록(서랍, 자판기 등)을 누르면 손에 든 아이템은 쓰지 않는다
        if (event.getClickedBlock() != null && FestivalGame.isMain(player.getWorld())
                && IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class).festival().quests.isSceneBlock(event.getClickedBlock())) return;

        List<ItemEffect> effects = CustomItems.getEffects(id);
        boolean hasRightClick = false;
        boolean consume = false;

        for (int i = 0; i < effects.size(); i++) {
            ItemEffect effect = effects.get(i);
            if (effect.trigger != ItemEffect.Trigger.RIGHT_CLICK) continue;
            hasRightClick = true;

            if (!offCooldown(player, id, i, effect.cooldownMs)) continue;
            run(effect, player, null);
            if (effect.consume) consume = true;
        }

        // 우클릭 효과가 있는 아이템은 쿨타임 중이어도 기본 우클릭 동작(블록 설치 등)을 막는다
        if (hasRightClick) event.setCancelled(true);
        if (consume) consumeOne(player, item);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player)) return;
        if (!(event.getEntity() instanceof LivingEntity)) return;

        Player attacker = (Player) event.getDamager();
        String id = CustomItems.getId(attacker.getInventory().getItemInMainHand());
        if (id == null) return;

        LivingEntity target = (LivingEntity) event.getEntity();
        List<ItemEffect> effects = CustomItems.getEffects(id);

        for (int i = 0; i < effects.size(); i++) {
            ItemEffect effect = effects.get(i);
            if (effect.trigger != ItemEffect.Trigger.HIT) continue;
            if (!offCooldown(attacker, id, i, effect.cooldownMs)) continue;
            run(effect, attacker, target);
        }
    }

    /** CRITICAL 효과가 있는 동안, 근접 공격은 뛰지 않아도 치명타(1.5배)가 된다. */
    @EventHandler(ignoreCancelled = true)
    public void onCriticalHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker) || !(event.getEntity() instanceof LivingEntity target)) return;
        if (event.getCause() != EntityDamageEvent.DamageCause.ENTITY_ATTACK || event.isCritical()) return;
        if (CRITICAL_UNTIL.getOrDefault(attacker.getUniqueId(), 0L) <= System.currentTimeMillis()) return;
        event.setDamage(event.getDamage() * 1.5);
        Location where = target.getLocation().add(0, target.getHeight() / 2, 0);
        where.getWorld().spawnParticle(Particle.CRIT, where, 12, 0.3, 0.4, 0.3, 0.2);
        where.getWorld().playSound(where, Sound.ENTITY_PLAYER_ATTACK_CRIT, 1f, 1f);
    }

    @EventHandler
    public void onDeath(PlayerDeathEvent event) {
        CRITICAL_UNTIL.remove(event.getEntity().getUniqueId());
    }

    public static void resetForRound(UUID player) {
        CRITICAL_UNTIL.remove(player);
        String prefix = player + ":";
        LAST_USED.keySet().removeIf(key -> key.startsWith(prefix));
    }

    private static void startCritical(Player user, int ticks) {
        UUID id = user.getUniqueId();
        long until = System.currentTimeMillis() + ticks * 50L;
        CRITICAL_UNTIL.put(id, until);
        Bukkit.getScheduler().runTaskLater(IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class), () -> {
            if (!CRITICAL_UNTIL.remove(id, until)) return; // 죽었거나 새로 썼다
            Player p = Bukkit.getPlayer(id);
            if (p != null) p.sendMessage(Messages.color("&7치명타 효과가 끝났습니다."));
        }, ticks);
    }

    /** 효과 한 건을 실행한다. target 은 HIT 일 때만 있다. */
    @SuppressWarnings("deprecation")
    private void run(ItemEffect effect, Player user, LivingEntity target) {
        for (ItemEffect.Action action : effect.actions) {
            switch (action.type) {
                case HEAL:
                    user.setHealth(Math.min(user.getHealth() + action.amount, user.getMaxHealth()));
                    break;
                case POTION: {
                    LivingEntity receiver = action.onTarget ? target : user;
                    if (receiver != null) {
                        receiver.addPotionEffect(new PotionEffect(action.potion, action.ticks, action.amplifier));
                    }
                    break;
                }
                case KNOCKBACK: {
                    if (target == null) break;
                    Vector push = target.getLocation().toVector().subtract(user.getLocation().toVector());
                    if (push.lengthSquared() == 0) break; // 같은 위치면 방향을 정할 수 없다
                    push.normalize().setY(action.lift);
                    target.setVelocity(target.getVelocity().add(push.multiply(action.strength)));
                    break;
                }
                case LAUNCH: {
                    if (target == null) break;
                    Vector launch = target.getVelocity();
                    launch.setY(action.height);
                    target.setVelocity(launch);
                    break;
                }
                case CRITICAL:
                    startCritical(user, action.ticks);
                    break;
                default:
                    break;
            }
        }

        // 소리/파티클: 우클릭은 사용자 위치, 공격 적중은 맞은 대상 위치
        Location where = (target != null ? target : user).getLocation();
        if (effect.sound != null) {
            where.getWorld().playSound(where, effect.sound, effect.soundVolume, effect.soundPitch);
        }
        if (effect.particle != null) {
            where.getWorld().spawnParticle(effect.particle, where.clone().add(0, 1.0, 0), effect.particleCount,
                    effect.particleSpread, effect.particleSpread, effect.particleSpread, effect.particleSpeed);
        }

        if (effect.message != null) user.sendMessage(effect.message);
        if (effect.targetMessage != null && target instanceof Player) {
            ((Player) target).sendMessage(effect.targetMessage);
        }
    }

    private boolean offCooldown(Player user, String itemId, int effectIndex, long cooldownMs) {
        if (cooldownMs <= 0) return true;
        String key = user.getUniqueId() + ":" + itemId + ":" + effectIndex;
        long now = System.currentTimeMillis();
        long last = LAST_USED.getOrDefault(key, 0L);
        if (now - last < cooldownMs) return false;
        LAST_USED.put(key, now);
        return true;
    }

    /** 손에 든 커스텀 아이템의 남은 재사용 대기시간(초). 효과가 여럿이면 가장 긴 것, 대기 중이 아니면 0 */
    public static int remainingCooldownSeconds(Player user) {
        String id = CustomItems.getId(user.getInventory().getItemInMainHand());
        if (id == null) return 0;
        long now = System.currentTimeMillis();
        int longest = 0;
        List<ItemEffect> effects = CustomItems.getEffects(id);
        for (int i = 0; i < effects.size(); i++) {
            Long last = LAST_USED.get(user.getUniqueId() + ":" + id + ":" + i);
            if (last != null) longest = Math.max(longest, remainingSeconds(last, now, effects.get(i).cooldownMs));
        }
        return longest;
    }

    /** 남은 시간을 초로 올림한다. 대기시간이 끝났으면 0 */
    static int remainingSeconds(long lastUsedMs, long nowMs, long cooldownMs) {
        long left = cooldownMs - (nowMs - lastUsedMs);
        return left <= 0 ? 0 : (int) ((left + 999) / 1000);
    }

    private void consumeOne(Player player, ItemStack item) {
        if (player.getGameMode() == GameMode.CREATIVE) return;
        if (item.getAmount() <= 1) {
            player.getInventory().setItemInMainHand(null);
        } else {
            item.setAmount(item.getAmount() - 1);
        }
    }
}
