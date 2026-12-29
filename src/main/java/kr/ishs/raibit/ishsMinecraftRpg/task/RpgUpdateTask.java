package kr.ishs.raibit.ishsMinecraftRpg.task;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.gui.SidebarMenu.Section;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.List;

/**
 * 1초마다 플레이어별 사이드바(내 정보와 진행 중인 퀘스트), 발광 효과, Tab 목록을 갱신한다.
 * 사이드바/Tab 문구와 줄 구성은 messages.yml 에서 온다.
 * (동아리 랭킹은 사이드바가 아니라 월드 랭킹판. ranking 패키지 참고)
 */
public class RpgUpdateTask implements Runnable {

    /** 사이드바에 보이는 최대 줄 수 */
    private static final int MAX_LINES = 15;

    private final IshsMinecraftRpg plugin;

    public RpgUpdateTask(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        for (Player p : Bukkit.getOnlinePlayers()) {
            updateScoreboard(p);
            applyPermanentEffects(p);
            updateTabList(p);
        }
    }

    @SuppressWarnings("deprecation")
    public void updateScoreboard(Player p) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null) return;

        Scoreboard board = Bukkit.getScoreboardManager().getNewScoreboard();
        Objective obj = board.registerNewObjective("is-rpg", "dummy", Messages.get("scoreboard.title"));
        obj.setDisplaySlot(DisplaySlot.SIDEBAR);

        double expRatio = pd.getRequiredExp() > 0 ? pd.getExperience() / pd.getRequiredExp() : 0.0;

        List<Component> lines = new ArrayList<>();
        lines.add(text(Section.INFO.heading(p)));
        if (Section.INFO.isOpen(p)) for (String line : Messages.list("scoreboard.lines",
                "level", pd.getLevel(),
                "player", p.getName(),
                "exp", String.format("%.1f", pd.getExperience()),
                "exp-required", (long) pd.getRequiredExp(),
                "str", pd.getStr(),
                "dex", pd.getDex(),
                "int", pd.getIntel(),
                "hp", pd.getHpStat(),
                "wis", pd.getWis(),
                "club", pd.hasClub() ? pd.getClub() : Messages.get("scoreboard.club-none"),
                "exp-percent", (int) Math.floor(Math.max(0.0, Math.min(1.0, expRatio)) * 100),
                "exp-bar", bar(expRatio, "scoreboard.bar-exp-color")))
            lines.add(text(line));
        if (Section.INFO.isOpen(p) || Section.QUESTS.isOpen(p)) lines.add(Component.empty());
        lines.add(text(Section.QUESTS.heading(p)));
        if (Section.QUESTS.isOpen(p)) {
            List<Component> quests = plugin.getAuthManager().isAuthenticated(p)
                    ? plugin.festival().quests.sidebar(p, MAX_LINES - lines.size()) : List.of();
            if (quests.isEmpty()) lines.add(text(Messages.get("scoreboard.quest-none")));
            else lines.addAll(quests);
        }

        // 줄마다 이름이 다른 점수를 만들고, 화면에는 그 이름 대신 문구를 보여 준다 (같은 문구의 줄도 합쳐지지 않는다)
        for (int i = 0; i < lines.size(); i++) {
            Score score = obj.getScore("line" + i);
            score.setScore(lines.size() - i);
            score.customName(lines.get(i));
        }

        p.setScoreboard(board);
    }

    private static Component text(String line) {
        return LegacyComponentSerializer.legacySection().deserialize(line);
    }

    /** messages.yml 의 scoreboard.bar-* 설정대로 막대 그래프를 만든다. */
    private static String bar(double ratio, String filledColorKey) {
        int length;
        try {
            length = Integer.parseInt(Messages.get("scoreboard.bar-length").trim());
        } catch (NumberFormatException e) {
            length = 10;
        }
        return ProgressBar.render(ratio, length,
                Messages.get(filledColorKey), Messages.get("scoreboard.bar-char-filled"),
                Messages.get("scoreboard.bar-empty-color"), Messages.get("scoreboard.bar-char-empty"));
    }

    /** REVEAL 의 seconds 는 최대 3600 */
    private static final int LONGEST_REVEAL_TICKS = 3600 * 20;

    private void applyPermanentEffects(Player p) {
        // 리로스쿨 인증(로그인)이 끝나기 전에는, 또는 규칙에서 꺼져 있으면 발광 효과를 켜지 않는다.
        boolean authenticated = plugin.getAuthManager().isAuthenticated(p);
        if (!GameplayConfig.glowingPlayers || !authenticated) {
            PotionEffect glow = p.getPotionEffect(PotionEffectType.GLOWING);
            // 거점 공격 아이템(REVEAL)이 건 짧은 발광은 남겨 두고, 아래에서 걸었던 상시 발광만 지운다.
            if (glow != null && (!authenticated || glow.getDuration() > LONGEST_REVEAL_TICKS)) {
                p.removePotionEffect(PotionEffectType.GLOWING);
            }
            return;
        }

        if (!p.hasPotionEffect(PotionEffectType.GLOWING)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 999999, 0, false, false, false));
        }
    }

    @SuppressWarnings("deprecation")
    private void updateTabList(Player p) {
        int online = Bukkit.getOnlinePlayers().size();
        String header = String.join("\n", Messages.list("tab.header", "online", online));
        String footer = String.join("\n", Messages.list("tab.footer", "online", online));
        p.setPlayerListHeaderFooter(header, footer);
    }
}
