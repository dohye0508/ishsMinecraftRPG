package kr.ishs.raibit.ishsMinecraftRpg.item;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.auth.AuthManager;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.util.Vector;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 커스텀 아이템 효과 실행기. 어떤 아이템이 어떤 효과를 내는지는 items.yml 의 effects 항목에 정의되어 있고,
 * 이 클래스는 그 정의대로 발동만 한다. (ItemEffect 참고)
 */
public class CustomItemListener implements Listener {

    /** 플레이어 UUID → 아이템 ID → 효과 번호별 마지막 발동 시각(ms) */
    private static final Map<UUID, Map<String, long[]>> LAST_USED = new HashMap<>();

    private final AuthManager authManager;

    public CustomItemListener() {
        this(null);
    }

    public CustomItemListener(IshsMinecraftRpg plugin) {
        this.authManager = plugin == null ? null : plugin.getAuthManager();
    }

    private boolean isAuthenticated(Player player) {
        AuthManager am = authManager != null
                ? authManager
                : IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class).getAuthManager();
        return am.isAuthenticated(player);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        LAST_USED.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler
    public void onInteract(PlayerInteractEvent event) {
        if (event.getHand() != EquipmentSlot.HAND) return;
        if (!event.getAction().isRightClick()) return;

        Player player = event.getPlayer();
        if (player.getGameMode() == GameMode.SPECTATOR || !isAuthenticated(player)) return;
        if (IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class).pictureGuide().showing(player)) return; // 그림 안내를 넘기는 클릭
        // What was held when they clicked: a quest may put its reward in the empty hand during this same event.
        ItemStack item = event.getItem();
        String id = CustomItems.getId(item);
        if (id == null) return;

        List<ItemEffect> effects = CustomItems.getEffects(id);
        boolean hasRightClick = false;
        boolean consume = false;

        for (int i = 0; i < effects.size(); i++) {
            ItemEffect effect = effects.get(i);
            if (effect.trigger != ItemEffect.Trigger.RIGHT_CLICK) continue;
            hasRightClick = true;

            if (!offCooldown(player, id, i, effects.size(), effect.cooldownMs)) continue;
            run(effect, player, null);
            if (effect.consume) consume = true;
        }

        // 우클릭 효과가 있는 아이템은 쿨타임 중이어도 기본 우클릭 동작(블록 설치 등)을 막는다
        if (hasRightClick) event.setCancelled(true);
        if (consume) consumeOne(player, item);
    }

    @EventHandler(ignoreCancelled = true)
    public void onHit(EntityDamageByEntityEvent event) {
        if (!(event.getDamager() instanceof Player attacker)) return;
        if (!(event.getEntity() instanceof LivingEntity target)) return;

        if (attacker.getGameMode() == GameMode.SPECTATOR || !isAuthenticated(attacker)) return;
        String id = CustomItems.getId(attacker.getInventory().getItemInMainHand());
        if (id == null) return;

        List<ItemEffect> effects = CustomItems.getEffects(id);
        for (int i = 0; i < effects.size(); i++) {
            ItemEffect effect = effects.get(i);
            if (effect.trigger != ItemEffect.Trigger.HIT) continue;
            if (!offCooldown(attacker, id, i, effects.size(), effect.cooldownMs)) continue;
            run(effect, attacker, target);
        }
    }

    /** 꽃처럼 놓을 수 있는 재질의 커스텀 아이템이 블록으로 바뀌어 사라지지 않게 한다 */
    @EventHandler(ignoreCancelled = true)
    public void onPlace(BlockPlaceEvent event) {
        if (CustomItems.getId(event.getItemInHand()) != null) event.setCancelled(true);
    }

    /** 맞을 때 원래 생기는 밀려남이 끝난 다음에 민다. 바로 밀면 그 밀려남이 덮어쓴다 */
    private static void afterHit(LivingEntity target, Runnable push) {
        Bukkit.getScheduler().runTask(IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class), () -> {
            if (target.isValid() && !target.isDead()) push.run();
        });
    }

    /** 효과 한 건을 실행한다. target 은 HIT 일 때만 있다. */
    @SuppressWarnings("deprecation")
    private void run(ItemEffect effect, Player user, LivingEntity target) {
        for (ItemEffect.Action action : effect.actions) {
            switch (action.type) {
                case HEAL:
                    IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class).getStatManager().heal(user, action.amount);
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
                    push.multiply(action.strength);
                    afterHit(target, () -> target.setVelocity(target.getVelocity().add(push)));
                    break;
                }
                case LAUNCH: {
                    if (target == null) break;
                    afterHit(target, () -> target.setVelocity(target.getVelocity().setY(action.height)));
                    break;
                }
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

    private boolean offCooldown(Player user, String itemId, int effectIndex, int effectCount, long cooldownMs) {
        if (cooldownMs <= 0) return true;
        Map<String, long[]> byItem = LAST_USED.computeIfAbsent(user.getUniqueId(), k -> new HashMap<>());
        long[] times = byItem.get(itemId);
        if (times == null) {
            times = new long[Math.max(effectCount, effectIndex + 1)];
            byItem.put(itemId, times);
        } else if (effectIndex >= times.length) {
            times = Arrays.copyOf(times, Math.max(effectCount, effectIndex + 1));
            byItem.put(itemId, times);
        }
        long now = System.currentTimeMillis();
        long last = times[effectIndex];
        if (last > 0 && now - last < cooldownMs) return false;
        times[effectIndex] = now;
        return true;
    }

    /** 손에 든 커스텀 아이템의 남은 재사용 대기시간(초). 효과가 여럿이면 가장 긴 것, 대기 중이 아니면 0 */
    public static int remainingCooldownSeconds(Player user) {
        Map<String, long[]> byItem = LAST_USED.get(user.getUniqueId());
        if (byItem == null || byItem.isEmpty()) return 0;
        String id = CustomItems.getId(user.getInventory().getItemInMainHand());
        if (id == null) return 0;
        long[] times = byItem.get(id);
        if (times == null) return 0;
        long now = System.currentTimeMillis();
        int longest = 0;
        List<ItemEffect> effects = CustomItems.getEffects(id);
        int limit = Math.min(effects.size(), times.length);
        for (int i = 0; i < limit; i++) {
            long last = times[i];
            if (last > 0) longest = Math.max(longest, remainingSeconds(last, now, effects.get(i).cooldownMs));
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
