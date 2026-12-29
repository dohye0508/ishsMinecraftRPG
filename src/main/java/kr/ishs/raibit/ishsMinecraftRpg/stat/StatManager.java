package kr.ishs.raibit.ishsMinecraftRpg.stat;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.item.CustomItemListener;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import net.md_5.bungee.api.ChatMessageType;
import net.md_5.bungee.api.chat.TextComponent;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashMap;
import java.util.Map;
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

    private final IshsMinecraftRpg plugin;
    private final PlayerManager playerManager;
    /** 안내 문구를 액션바에 띄운 플레이어 → 평소 HP 표시로 돌아갈 시각(밀리초) */
    private final Map<UUID, Long> noticeUntil = new HashMap<>();

    public StatManager(IshsMinecraftRpg plugin, PlayerManager playerManager) {
        this.plugin = plugin;
        this.playerManager = playerManager;
    }

    public void applyStats(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null) return;

        double maxHp = GameplayConfig.maxHp(data.getHpStat());
        data.setMaxHp(maxHp);

        // 접속 시 체력을 최대로 설정 (또는 저장된 값 로드 후 보정)
        if (data.getCurrentHp() <= 0 || data.getCurrentHp() > maxHp) {
            data.setCurrentHp(maxHp);
        }

        player.setWalkSpeed(GameplayConfig.walkSpeed(data.getDex()));

        updateHealthBar(player);
    }

    /** 하트 기준으로 회복한다. points 2 = 하트 1칸 = 최대 HP 의 10%. 최대 HP 가 얼마든 화면에 보이는 만큼 찬다 */
    @SuppressWarnings("deprecation")
    public void heal(Player player, double points) {
        if (player.isDead()) return;
        player.setHealth(Math.min(player.getMaxHealth(), player.getHealth() + points));
        updateActionBar(player);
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
        double currentHp = data.getCurrentHp();

        player.setMaxHealth(VANILLA_HEALTH_BAR);
        // 현재 체력을 비율에 맞게 설정, 최소 1.0으로 설정하여 죽지 않게 함
        player.setHealth(Math.max(1.0, (currentHp / maxHp) * VANILLA_HEALTH_BAR));
    }

    public void updateActionBar(Player player) {
        PlayerData data = playerManager.getPlayerData(player.getUniqueId());
        if (data == null || !player.isOnline()) return;
        readHealthBar(player);

        String text = Messages.get("stat.actionbar",
                "hp", (int) data.getCurrentHp(), "max-hp", (int) data.getMaxHp());
        // 베드락에는 자바의 아이템 쿨타임 그림이 보이지 않으므로 글자로 보여 준다
        int cooldown = CustomItemListener.remainingCooldownSeconds(player);
        if (cooldown > 0) text += Messages.get("stat.actionbar-cooldown", "seconds", cooldown);
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
    }

    /** 안내 문구를 액션바에 띄운다. 잠시 동안 평소 HP 표시가 덮어쓰지 않는다 */
    public void notice(Player player, String text) {
        noticeUntil.put(player.getUniqueId(), System.currentTimeMillis() + NOTICE_MILLIS);
        player.spigot().sendMessage(ChatMessageType.ACTION_BAR, TextComponent.fromLegacyText(text));
    }

    public void startActionBarTask() {
        new BukkitRunnable() {
            @Override
            public void run() {
                long now = System.currentTimeMillis();
                noticeUntil.values().removeIf(until -> until <= now);
                for (Player player : plugin.getServer().getOnlinePlayers()) {
                    if (noticeUntil.containsKey(player.getUniqueId())) continue;
                    updateActionBar(player);
                }
            }
        }.runTaskTimer(plugin, 0L, 5L); // 0.25초(5틱) 간격으로 실행
    }
}
