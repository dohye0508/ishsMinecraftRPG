package kr.ishs.raibit.ishsMinecraftRpg.stat;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalGame;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItemListener;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 스탯으로 능력치(최대 HP, 걷기 속도)를 계산해 적용하고 체력 표시를 갱신한다.
 * 계산 공식의 수치는 gameplay.yml (GameplayConfig)에서 온다.
 */
public class StatManager {

    /** 마인크래프트 기본 체력바는 칸 수(20)가 고정이라, 커스텀 HP를 이 비율로 환산해 보여 준다. */
    private static final double VANILLA_HEALTH_BAR = 20.0;
    /** 안내 문구가 액션바에 머무는 시간 */
    private static final long NOTICE_MILLIS = 1500;
    /** 값이 변하지 않았을 때 액션바를 유지하기 위한 재전송 간격 */
    private static final long ACTION_BAR_KEEPALIVE_MS = 1000L;

    private record ActionBarState(int hp, int maxHp, int cooldown, long msgVersion, long lastSentMs, Component component) {}

    private final IshsMinecraftRpg plugin;
    private final PlayerManager playerManager;
    /** 안내 문구를 액션바에 띄운 플레이어 → 평소 HP 표시로 돌아갈 시각(밀리초) */
    private final Map<UUID, Long> noticeUntil = new HashMap<>();
    /** 마지막으로 보낸 액션바 상태 (변경 없을 때 패킷·Component 할당 절감) */
    private final Map<UUID, ActionBarState> actionBarStates = new HashMap<>();

    public StatManager(IshsMinecraftRpg plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
    }

    public void applyStats(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        double maxHp = GameplayConfig.maxHp(data.getEffectiveHpStat());
        data.setMaxHp(maxHp);

        // 접속 시 체력을 최대로 설정 (또는 저장된 값 로드 후 보정)
        if (data.getCurrentHp() <= 0 || data.getCurrentHp() > maxHp) {
            data.setCurrentHp(maxHp);
        }

        player.setWalkSpeed(GameplayConfig.walkSpeed(data.getEffectiveDex()));

        updateHealthBar(player);
    }

    /** 하트 기준으로 회복한다. points 2 = 하트 1칸 = 최대 HP 의 10%. 최대 HP 가 얼마든 화면에 보이는 만큼 찬다 */
    @SuppressWarnings("deprecation")
    public void heal(Player player, double points) {
        if (player.isDead()) return;
        player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + points));
        updateActionBar(player);
    }

    /** 저절로 차는 몫을 회복한다. HP 표시는 평소 갱신에 맡겨, 떠 있는 안내 문구를 덮지 않는다 */
    @SuppressWarnings("deprecation")
    public void regenerate(Player player) {
        double max = player.getMaxHealth();
        if (player.isDead() || player.getHealth() >= max) return;
        player.setHealth(Math.min(max, player.getHealth() + GameplayConfig.regenHearts * 2));
    }

    /** 마인크래프트 체력(하트)을 HP 로 옮겨 적는다. 피해와 회복은 마인크래프트가 하트로 처리한다 */
    public void readHealthBar(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data != null && data.getMaxHp() > 0) data.setCurrentHp(toHp(player.getHealth(), data.getMaxHp()));
    }

    /** 하트 점수(하트 1칸 = 2)를 HP 로 바꾼다 */
    public static double toHp(double points, double maxHp) {
        return points * maxHp / VANILLA_HEALTH_BAR;
    }

    /** HP 를 하트 점수로 바꾼다 */
    public static double toHearts(double hp, double maxHp) {
        return hp * VANILLA_HEALTH_BAR / maxHp;
    }

    @SuppressWarnings("deprecation")
    public void updateHealthBar(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        double maxHp = data.getMaxHp();
        if (!Double.isFinite(maxHp) || maxHp <= 0.0) return;
        double currentHp = data.getCurrentHp();

        player.setMaxHealth(VANILLA_HEALTH_BAR);
        // 현재 체력을 [1.0, VANILLA_HEALTH_BAR] 범위로 클램핑하여 예외 및 의도치 않은 즉사 방지
        player.setHealth(scaledHealth(currentHp, maxHp));
    }

    static double scaledHealth(double currentHp, double maxHp) {
        if (!Double.isFinite(maxHp) || maxHp <= 0.0 || !Double.isFinite(currentHp)) {
            return VANILLA_HEALTH_BAR;
        }
        double scaled = (currentHp / maxHp) * VANILLA_HEALTH_BAR;
        return Math.max(1.0, Math.min(VANILLA_HEALTH_BAR, scaled));
    }

    public void updateActionBar(Player player) {
        updateActionBar(player, System.currentTimeMillis());
    }

    private void updateActionBar(Player player, long now) {
        if (FestivalGame.isQuasar(player.getWorld())) return; // 우주에서는 중력 안내가 이 자리를 쓴다
        UUID uuid = player.getUniqueId();
        PlayerData data = playerManager.getPlayerData(uuid);
        if (data == null || !player.isOnline()) return;
        readHealthBar(player);

        int hp = (int) data.getCurrentHp();
        int maxHp = (int) data.getMaxHp();
        // 베드락에는 자바의 아이템 쿨타임 그림이 보이지 않으므로 글자로 보여 준다
        int cooldown = CustomItemListener.remainingCooldownSeconds(player);
        long msgVersion = Messages.version();

        ActionBarState prev = actionBarStates.get(uuid);
        boolean same = prev != null
                && prev.hp() == hp
                && prev.maxHp() == maxHp
                && prev.cooldown() == cooldown
                && prev.msgVersion() == msgVersion;
        if (same && now - prev.lastSentMs() < ACTION_BAR_KEEPALIVE_MS) return;

        Component component;
        if (same) {
            component = prev.component();
        } else {
            String text = Messages.get("stat.actionbar", "hp", hp, "max-hp", maxHp);
            if (cooldown > 0) text += Messages.get("stat.actionbar-cooldown", "seconds", cooldown);
            component = LegacyComponentSerializer.legacySection().deserialize(text);
        }
        player.sendActionBar(component);
        actionBarStates.put(uuid, new ActionBarState(hp, maxHp, cooldown, msgVersion, now, component));
    }

    /** 안내 문구를 액션바에 띄운다. 잠시 동안 평소 HP 표시가 덮어쓰지 않는다 */
    public void notice(Player player, String text) {
        notice(player, LegacyComponentSerializer.legacySection().deserialize(text));
    }

    public void notice(Player player, Component text) {
        if (FestivalGame.isQuasar(player.getWorld())) {
            player.sendMessage(text);
            return;
        }
        UUID uuid = player.getUniqueId();
        noticeUntil.put(uuid, System.currentTimeMillis() + NOTICE_MILLIS);
        actionBarStates.remove(uuid);
        player.sendActionBar(text);
    }

    public void onQuit(UUID uuid) {
        noticeUntil.remove(uuid);
        actionBarStates.remove(uuid);
    }

    public void startActionBarTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                noticeUntil.values().removeIf(until -> until <= now);
                Collection<? extends Player> online = plugin.getServer().getOnlinePlayers();
                Set<UUID> onlineUuids = actionBarStates.size() > online.size() ? new HashSet<>(online.size() * 2) : null;
                for (Player player : online) {
                    UUID uuid = player.getUniqueId();
                    if (onlineUuids != null) onlineUuids.add(uuid);
                    if (noticeUntil.containsKey(uuid)) continue;
                    updateActionBar(player, now);
                }
                if (onlineUuids != null) {
                    actionBarStates.keySet().removeIf(id -> !onlineUuids.contains(id));
                }
            }
        }.runTaskTimer(plugin, 0L, 5L); // 0.25초(5틱) 간격으로 실행 (변경 없을 시 1초마다 유지 패킷만 전송)
    }
}
