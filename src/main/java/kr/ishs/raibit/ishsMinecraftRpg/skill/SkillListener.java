package kr.ishs.raibit.ishsMinecraftRpg.skill;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.skill.status.Status;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Fireball;
import org.bukkit.entity.Player;
import org.bukkit.entity.Projectile;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.block.BlockPlaceEvent;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityExplodeEvent;
import org.bukkit.event.entity.EntityPotionEffectEvent;
import org.bukkit.event.entity.ExplosionPrimeEvent;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.entity.ProjectileHitEvent;
import org.bukkit.event.hanging.HangingBreakByEntityEvent;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.entity.HumanEntity;
import org.bukkit.event.entity.ItemSpawnEvent;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.inventory.InventoryDragEvent;
import org.bukkit.event.inventory.PrepareItemCraftEvent;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerGameModeChangeEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerItemConsumeEvent;
import org.bukkit.event.player.PlayerItemDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.event.world.EntitiesLoadEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 스킬 프레임워크 이벤트 처리:
 * 핫바 스킬 아이템 사용(우클릭 시전, Shift+우클릭 전환)과 보호(버리기/옮기기/왼손/상자/액자/죽을 때 떨어짐 막기),
 * 무적/빙결, 패시브 훅(피해, 포션), 스킬 화염구, 접속/나가기/죽음/리스폰 때 정리와 핫바 지급.
 */
public final class SkillListener implements Listener {

    /** 같은 클릭이 두 번 들어오는 것(블록 + 공중)을 막는 간격 */
    private static final long CLICK_DEBOUNCE_MS = 150;
    /** 이보다 긴 포션 효과는 "영구"로 보고 패시브가 건드리지 않는다 (발광 등) */
    private static final int PERMANENT_POTION_TICKS = 20 * 60 * 20;

    private final SkillService service;
    private final SkillHotbar hotbar;
    private final Map<UUID, Long> lastClick = new HashMap<>();
    /** 다음 틱에 열린 창의 스킬 아이템을 치우고 핫바를 다시 맞출 플레이어 */
    private final Set<UUID> repairQueued = new HashSet<>();
    private boolean reAddingPotion;

    public SkillListener(SkillService service) {
        this.service = service;
        this.hotbar = service.hotbar();
    }

    // ===== 스킬 아이템 사용 =====

    @EventHandler(priority = EventPriority.LOW)
    public void onInteract(PlayerInteractEvent event) {
        ItemStack item = event.getItem();
        if (!hotbar.isSkillItem(item)) return;
        Action a = event.getAction();
        if (a != Action.RIGHT_CLICK_AIR && a != Action.RIGHT_CLICK_BLOCK) return; // 왼클릭은 그대로 둔다
        // 포털이나 자기 거점 신호기처럼 FestivalRules 가 먼저 처리한 클릭: 이동·수리만 하고 스킬은 쓰지 않는다
        boolean handled = a == Action.RIGHT_CLICK_BLOCK && event.useInteractedBlock() == Event.Result.DENY;
        // 진주 던지기, 사과 먹기, 블록 설치 등 바닐라 사용을 모두 막는다
        event.setUseItemInHand(Event.Result.DENY);
        // 문과 상자는 스킬을 쓰지 않고 그대로 연다. 웅크리면 바닐라처럼 열지 않고 스킬을 쓴다
        if (a == Action.RIGHT_CLICK_BLOCK && !handled && !event.getPlayer().isSneaking()
                && opensByHand(event.getClickedBlock())) return;
        event.setUseInteractedBlock(Event.Result.DENY);
        if (event.getHand() == EquipmentSlot.HAND && !handled) use(event.getPlayer());
    }

    /** 손으로 여는 문과 상자. 철문은 손으로 열리지 않으므로 뺀다. (다락문은 _TRAPDOOR 라 해당하지 않는다) */
    private static boolean opensByHand(Block block) {
        if (block == null) return false;
        Material type = block.getType();
        String name = type.name();
        return (name.endsWith("_DOOR") && type != Material.IRON_DOOR) || name.endsWith("CHEST");
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractEntity(PlayerInteractEntityEvent event) {
        Player p = event.getPlayer();
        ItemStack item = event.getHand() == EquipmentSlot.HAND
                ? p.getInventory().getItemInMainHand() : p.getInventory().getItemInOffHand();
        if (!hotbar.isSkillItem(item)) return;
        event.setCancelled(true); // 액자에 넣기, 동물 먹이 주기 등 막기
        if (event.getHand() == EquipmentSlot.HAND) use(p);
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onInteractAtEntity(PlayerInteractAtEntityEvent event) {
        Player p = event.getPlayer();
        if (hotbar.isSkillItem(p.getInventory().getItemInMainHand()) || hotbar.isSkillItem(p.getInventory().getItemInOffHand())) {
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.LOW)
    public void onArmorStand(PlayerArmorStandManipulateEvent event) {
        if (hotbar.isSkillItem(event.getPlayerItem())) event.setCancelled(true);
    }

    private void use(Player p) {
        long now = System.currentTimeMillis();
        Long last = lastClick.get(p.getUniqueId());
        if (last != null && now - last < CLICK_DEBOUNCE_MS) return;
        lastClick.put(p.getUniqueId(), now);

        int slot = p.getInventory().getHeldItemSlot();
        SkillDef def = SkillConfig.skill(hotbar.skillKeyOf(p.getInventory().getItemInMainHand()));
        if (def == null || def.slot != slot) {
            service.refresh(p); // 설정이 바뀌어 없어진 스킬 등
            return;
        }
        ClubSkillFile kit = service.kitOf(p);
        // 같은 칸 전환은 스태프 키트만 (축제 동아리는 칸마다 스킬 하나: 베드락에서도 쓰기 쉽게)
        if (p.isSneaking() && kit != null && kit.staffKit) {
            SkillDef next = hotbar.cycle(p, slot);
            if (next != null) {
                Messages.send(p, "skill.cycled", "skill", Messages.color(next.name));
                return;
            }
        }
        service.tryCast(p, def);
    }

    // ===== 스킬 아이템 보호 =====

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrop(PlayerDropItemEvent event) {
        if (hotbar.isSkillItem(event.getItemDrop().getItemStack())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onClick(InventoryClickEvent event) {
        if (!(event.getWhoClicked() instanceof Player p)) return;
        // 레시피 책/거래 자동 채우기로 제작 칸이나 거래 칸에 들어간 스킬 아이템: 결과를 못 가져가게 막고 치운다 (복사/분실 방지)
        if (hotbar.containsSkillItem(foreignTop(event.getView()))) {
            event.setCancelled(true);
            queueRepair(p);
            return;
        }
        boolean locked = hotbar.isSkillItem(event.getCurrentItem()) || hotbar.isSkillItem(event.getCursor());
        if (!locked && event.getClick() == ClickType.NUMBER_KEY && event.getHotbarButton() >= 0) {
            locked = hotbar.isSkillItem(p.getInventory().getItem(event.getHotbarButton()));
        }
        if (!locked && event.getClick() == ClickType.SWAP_OFFHAND) {
            locked = hotbar.isSkillItem(p.getInventory().getItemInOffHand());
        }
        if (locked) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onDrag(InventoryDragEvent event) {
        if (hotbar.isSkillItem(event.getOldCursor())) event.setCancelled(true);
    }

    /** 레시피 책 자동 채우기로 제작 칸에 스킬 아이템이 들어가면 결과를 없앤다 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onPrepareCraft(PrepareItemCraftEvent event) {
        if (!hotbar.containsSkillItem(event.getInventory())) return;
        event.getInventory().setResult(null);
        for (HumanEntity h : event.getViewers()) if (h instanceof Player p) queueRepair(p);
    }

    /** 창을 닫을 때 제작/거래 칸에 남은 스킬 아이템은 돌려받거나 바닥에 떨어지기 전에 지운다 (핫바는 다시 만든다) */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onClose(InventoryCloseEvent event) {
        if (!(event.getPlayer() instanceof Player p)) return;
        if (hotbar.purge(foreignTop(event.getView()))) queueRepair(p);
    }

    /** 스킬 아이템(책과 깃펜 모양)의 내용 편집/서명을 막는다 */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onEditBook(PlayerEditBookEvent event) {
        if (hotbar.isSkillMeta(event.getPreviousBookMeta())) event.setCancelled(true);
    }

    /** 어떤 경로로든 스킬 아이템이 바닥에 떨어지려 하면 없앤다 (주운 사람이 쓰거나 복사하지 못하게) */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onItemSpawn(ItemSpawnEvent event) {
        if (hotbar.isSkillItem(event.getEntity().getItemStack())) event.setCancelled(true);
    }

    /**
     * 창 위쪽 칸(제작대, 거래, 상자 등). 다른 플레이어의 인벤토리를 여는 경우(관리자 인벤 보기)는
     * 그 사람의 핫바 스킬 아이템이 정상적으로 들어 있으므로 null 로 보고 건드리지 않는다.
     */
    private static org.bukkit.inventory.Inventory foreignTop(org.bukkit.inventory.InventoryView view) {
        if (view == null) return null;
        org.bukkit.inventory.Inventory top = view.getTopInventory();
        return top instanceof org.bukkit.inventory.PlayerInventory ? null : top;
    }

    /** 다음 틱에 열린 창의 스킬 아이템을 치우고 핫바를 다시 맞춘다 (같은 틱에 여러 번 불려도 한 번만) */
    private void queueRepair(Player p) {
        if (!repairQueued.add(p.getUniqueId())) return;
        Bukkit.getScheduler().runTask(service.plugin(), () -> {
            repairQueued.remove(p.getUniqueId());
            if (!p.isOnline()) return;
            hotbar.purge(foreignTop(p.getOpenInventory()));
            if (hotbar.isSkillItem(p.getItemOnCursor())) p.setItemOnCursor(null);
            service.refresh(p);
        });
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onSwapHands(PlayerSwapHandItemsEvent event) {
        if (hotbar.isSkillItem(event.getMainHandItem()) || hotbar.isSkillItem(event.getOffHandItem())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onConsume(PlayerItemConsumeEvent event) {
        if (hotbar.isSkillItem(event.getItem())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onPlace(BlockPlaceEvent event) {
        if (hotbar.isSkillItem(event.getItemInHand())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onItemDamage(PlayerItemDamageEvent event) {
        if (hotbar.isSkillItem(event.getItem())) event.setCancelled(true);
    }

    // ===== 접속 / 나가기 / 죽음 =====

    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player p = event.getPlayer();
        service.status().onJoin(p); // 서버가 꺼져 되돌리지 못한 임시 게임모드
        Bukkit.getScheduler().runTaskLater(service.plugin(), () -> {
            if (p.isOnline()) service.refresh(p);
        }, 1L);
    }

    @EventHandler(priority = EventPriority.LOWEST)
    public void onQuit(PlayerQuitEvent event) {
        service.cleanup(event.getPlayer(), CleanupReason.QUIT);
        lastClick.remove(event.getPlayer().getUniqueId());
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onDeath(PlayerDeathEvent event) {
        event.getDrops().removeIf(hotbar::isSkillItem);
        service.cleanup(event.getEntity(), CleanupReason.DEATH);
    }

    /** 관전이 되면(탈락 등) 시전 중인 스킬을 끝내고 아이템을 거둔다. 관전에서 돌아오면 다시 준다 */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onGameMode(PlayerGameModeChangeEvent event) {
        Player p = event.getPlayer();
        // 스킬이 건 임시 관전(RAIBIT)은 저장된 원래 상태가 먼저 기록되므로 여기서 끝내지 않는다
        if (event.getNewGameMode() == org.bukkit.GameMode.SPECTATOR && !service.status().isTempGameMode(p)) {
            service.cleanup(p, CleanupReason.SPECTATE);
        }
        Bukkit.getScheduler().runTask(service.plugin(), () -> {
            if (p.isOnline()) service.refresh(p);
        });
    }

    /** 다른 월드로 가면 시전 중인 스킬(예약 작업, 포탑, 조종)을 끝낸다 */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onWorldChange(PlayerChangedWorldEvent event) {
        service.cleanup(event.getPlayer(), CleanupReason.WORLD_CHANGE);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRespawn(PlayerRespawnEvent event) {
        Player p = event.getPlayer();
        Bukkit.getScheduler().runTaskLater(service.plugin(), () -> {
            if (p.isOnline()) service.refresh(p);
        }, 1L);
    }

    // ===== 상태: 무적, 빙결 =====

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onAnyDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof Player p && service.status().has(p, Status.INVULNERABLE)) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onMove(PlayerMoveEvent event) {
        Player p = event.getPlayer();
        if (!service.status().has(p, Status.FREEZE)) return;
        Location from = event.getFrom();
        Location to = event.getTo();
        if (from.getX() == to.getX() && from.getZ() == to.getZ() && to.getY() <= from.getY()) return; // 회전/낙하는 허용
        Location fixed = from.clone();
        fixed.setYaw(to.getYaw());
        fixed.setPitch(to.getPitch());
        fixed.setY(Math.min(from.getY(), to.getY()));
        event.setTo(fixed);
    }

    // ===== 패시브 훅 =====

    /** RpgListener 의 PvP 규칙(같은 priority, 먼저 등록됨)이 취소하지 않은 플레이어 간 피해에만 */
    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPlayerDamage(EntityDamageByEntityEvent event) {
        Entity damager = event.getDamager();
        if (SkillEffects.isSkillFireball(damager) || SkillEffects.isSkillFireball(event.getEntity())) {
            event.setCancelled(true); // 화염구 피해는 폭발 처리에서 직접 준다. 튕겨 내기도 막는다
            return;
        }
        if (!(event.getEntity() instanceof Player victim)) return;
        Player attacker = null;
        if (damager instanceof Player p) attacker = p;
        else if (damager instanceof Projectile proj && proj.getShooter() instanceof Player p) attacker = p;
        if (attacker == null || attacker.equals(victim)) return;
        double before = event.getDamage();
        double after = service.applyDamageHooks(attacker, victim, before, event);
        // 스킬 피해는 공격 패시브로 늘어나지 않는다 (applyDamageHooks 가 공격자 단계에서 자른다)
        if (after != before) event.setDamage(after);
    }

    @EventHandler(priority = EventPriority.NORMAL, ignoreCancelled = true)
    public void onPotion(EntityPotionEffectEvent event) {
        if (reAddingPotion || !(event.getEntity() instanceof Player p)) return;
        if (event.getAction() != EntityPotionEffectEvent.Action.ADDED && event.getAction() != EntityPotionEffectEvent.Action.CHANGED) return;
        PotionEffect effect = event.getNewEffect();
        if (effect == null || effect.isInfinite() || effect.getDuration() > PERMANENT_POTION_TICKS) return;
        int ticks = service.applyPotionHooks(p, effect, effect.getDuration());
        if (ticks == effect.getDuration()) return;
        event.setCancelled(true);
        if (ticks <= 0) return;
        PotionEffect changed = new PotionEffect(effect.getType(), ticks, effect.getAmplifier(), effect.isAmbient(),
                effect.hasParticles(), effect.hasIcon());
        Bukkit.getScheduler().runTask(service.plugin(), () -> {
            if (!p.isOnline()) return;
            reAddingPotion = true;
            try {
                p.addPotionEffect(changed);
            } finally {
                reAddingPotion = false;
            }
        });
    }

    // ===== 스킬 화염구: 블록 피해 없음, 플레이어에게만 =====

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onProjectileHit(ProjectileHitEvent event) {
        if (!(event.getEntity() instanceof Fireball fb) || !SkillEffects.isSkillFireball(fb)) return;
        event.setCancelled(true);
        SkillEffects.explodeFireball(service, fb);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplosionPrime(ExplosionPrimeEvent event) {
        if (SkillEffects.isSkillFireball(event.getEntity())) event.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onExplode(EntityExplodeEvent event) {
        if (SkillEffects.isSkillFireball(event.getEntity())) {
            event.blockList().clear();
            event.setCancelled(true);
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    public void onHangingBreak(HangingBreakByEntityEvent event) {
        if (SkillEffects.isSkillFireball(event.getRemover())) event.setCancelled(true);
    }

    /** 서버가 갑자기 꺼져 남은 스킬 소환물은 다시 불러올 때 지운다 */
    @EventHandler
    public void onEntitiesLoad(EntitiesLoadEvent event) {
        for (Entity e : event.getEntities()) {
            if (service.tasks().isSkillEntity(e) && !service.tasks().isTracked(e)) e.remove();
        }
    }
}
