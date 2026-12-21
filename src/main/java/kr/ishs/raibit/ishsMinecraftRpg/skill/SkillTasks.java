package kr.ishs.raibit.ishsMinecraftRpg.skill;

import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.IntConsumer;

/**
 * 스킬이 예약한 작업과 소환한 엔티티를 "주인" 플레이어별로 기억했다가, 주인이 나가거나 죽을 때,
 * 플러그인 종료/설정리로드 때 한꺼번에 취소/제거한다. 동아리 코드는 Bukkit 스케줄러 대신 이것을 쓴다.
 */
public final class SkillTasks {

    private final Plugin plugin;
    private final NamespacedKey entityKey;
    private final Map<UUID, List<BukkitTask>> tasks = new HashMap<>();
    private final Map<UUID, List<Entity>> entities = new HashMap<>();

    public SkillTasks(Plugin plugin) {
        this.plugin = plugin;
        this.entityKey = new NamespacedKey(plugin, "skill_entity");
    }

    /** delay 틱 뒤에 한 번 */
    public BukkitTask runLater(UUID owner, long delay, Runnable body) {
        BukkitTask[] self = new BukkitTask[1];
        self[0] = Bukkit.getScheduler().runTaskLater(plugin, () -> {
            untrack(owner, self[0]);
            body.run();
        }, Math.max(0, delay));
        return track(owner, self[0]);
    }

    /** delay 틱 뒤부터 period 틱마다. body 가 받은 task 를 cancel() 하면 멈춘다 */
    public BukkitTask runTimer(UUID owner, long delay, long period, Consumer<BukkitTask> body) {
        BukkitTask[] self = new BukkitTask[1];
        self[0] = Bukkit.getScheduler().runTaskTimer(plugin, () -> body.accept(self[0]), Math.max(0, delay), Math.max(1, period));
        return track(owner, self[0]);
    }

    /** delay 틱 뒤부터 period 틱마다 times 번. body 는 0 부터 시작하는 회차 번호를 받는다 */
    public BukkitTask repeat(UUID owner, long delay, long period, int times, IntConsumer body) {
        int[] i = {0};
        return runTimer(owner, delay, period, task -> {
            if (i[0] >= times) {
                task.cancel();
                return;
            }
            body.accept(i[0]++);
            if (i[0] >= times) task.cancel();
        });
    }

    /**
     * 소환한 엔티티를 기억한다. 저장되지 않게(persistent=false) 하고 표시를 붙여,
     * 서버가 갑자기 꺼져 남은 것도 다음에 불러올 때 지운다.
     */
    public <T extends Entity> T track(UUID owner, T entity) {
        entity.setPersistent(false);
        entity.getPersistentDataContainer().set(entityKey, PersistentDataType.BYTE, (byte) 1);
        List<Entity> list = entities.computeIfAbsent(owner, k -> new ArrayList<>());
        list.removeIf(e -> !e.isValid());
        list.add(entity);
        return entity;
    }

    /** 스킬이 소환한 엔티티 표시가 있는지 */
    public boolean isSkillEntity(Entity e) {
        return e.getPersistentDataContainer().has(entityKey, PersistentDataType.BYTE);
    }

    /** 지금 기억하고 있는 (살아 있는) 엔티티인지 */
    public boolean isTracked(Entity e) {
        for (List<Entity> list : entities.values()) if (list.contains(e)) return true;
        return false;
    }

    /** 주인의 작업 취소 + 엔티티 제거 */
    public void cancel(UUID owner) {
        List<BukkitTask> t = tasks.remove(owner);
        if (t != null) for (BukkitTask task : t) task.cancel();
        List<Entity> e = entities.remove(owner);
        if (e != null) for (Entity entity : e) if (entity.isValid()) entity.remove();
    }

    /** 모두 취소/제거 */
    public void cancelAll() {
        for (UUID owner : new ArrayList<>(tasks.keySet())) cancel(owner);
        for (UUID owner : new ArrayList<>(entities.keySet())) cancel(owner);
    }

    private BukkitTask track(UUID owner, BukkitTask task) {
        List<BukkitTask> list = tasks.computeIfAbsent(owner, k -> new ArrayList<>());
        list.removeIf(BukkitTask::isCancelled);
        list.add(task);
        return task;
    }

    private void untrack(UUID owner, BukkitTask task) {
        List<BukkitTask> list = tasks.get(owner);
        if (list != null) list.remove(task);
    }
}
