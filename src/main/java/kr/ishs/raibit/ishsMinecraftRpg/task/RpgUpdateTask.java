package kr.ishs.raibit.ishsMinecraftRpg.task;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Scoreboard;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 1초마다 플레이어별 사이드바, 발광 효과, Tab 목록을 갱신한다.
 * 사이드바/Tab 문구와 줄 구성은 messages.yml 에서 온다.
 * (동아리 랭킹은 사이드바가 아니라 월드 랭킹판. ranking 패키지 참고)
 */
public class RpgUpdateTask implements Runnable {

    private static final class HudState {
        Scoreboard board;
        Objective objective;
        String lastTitle;
        List<String> lastEntries = List.of();
        int lastTabOnline = -1;
        long lastTabVersion = -1L;
    }

    record SidebarDiff(List<String> removals, Map<String, Integer> updates) {}

    private final IshsMinecraftRpg plugin;
    private final Map<UUID, HudState> hudStates = new HashMap<>();

    private long cachedMsgVersion = -1L;
    private int barLength = 10;
    private String barExpColor = "";
    private String barFilledChar = "";
    private String barEmptyColor = "";
    private String barEmptyChar = "";
    private String scoreboardTitle = "";
    private String clubNone = "";

    private int cachedTabOnline = -1;
    private long cachedTabVersion = -1L;
    private String tabHeader = "";
    private String tabFooter = "";

    public RpgUpdateTask(IshsMinecraftRpg plugin) {
        this.plugin = plugin;
    }

    @Override
    public void run() {
        Collection<? extends Player> online = Bukkit.getOnlinePlayers();
        int onlineCount = online.size();
        long msgVersion = Messages.version();
        refreshTemplates(msgVersion, onlineCount);

        Set<UUID> onlineUuids = hudStates.size() > onlineCount ? new HashSet<>(onlineCount * 2) : null;
        for (Player p : online) {
            UUID uuid = p.getUniqueId();
            if (onlineUuids != null) onlineUuids.add(uuid);
            HudState state = hudStates.computeIfAbsent(uuid, k -> new HudState());
            updateScoreboard(p, state);
            applyPermanentEffects(p);
            updateTabList(p, state, onlineCount, msgVersion);
        }
        if (onlineUuids != null) {
            hudStates.keySet().removeIf(id -> !onlineUuids.contains(id));
        }
    }

    private void refreshTemplates(long msgVersion, int onlineCount) {
        if (cachedMsgVersion != msgVersion) {
            cachedMsgVersion = msgVersion;
            try {
                barLength = Integer.parseInt(Messages.get("scoreboard.bar-length").trim());
            } catch (NumberFormatException e) {
                barLength = 10;
            }
            barExpColor = Messages.get("scoreboard.bar-exp-color");
            barFilledChar = Messages.get("scoreboard.bar-char-filled");
            barEmptyColor = Messages.get("scoreboard.bar-empty-color");
            barEmptyChar = Messages.get("scoreboard.bar-char-empty");
            scoreboardTitle = Messages.get("scoreboard.title");
            clubNone = Messages.get("scoreboard.club-none");
        }
        if (cachedTabOnline != onlineCount || cachedTabVersion != msgVersion) {
            cachedTabOnline = onlineCount;
            cachedTabVersion = msgVersion;
            tabHeader = String.join("\n", Messages.list("tab.header", "online", onlineCount));
            tabFooter = String.join("\n", Messages.list("tab.footer", "online", onlineCount));
        }
    }

    @SuppressWarnings("deprecation")
    private void updateScoreboard(Player p, HudState state) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null) return;

        double expRatio = pd.getRequiredExp() > 0 ? pd.getExperience() / pd.getRequiredExp() : 0.0;
        List<String> lines = Messages.list("scoreboard.lines",
                "level", pd.getLevel(),
                "player", p.getName(),
                "exp", String.format("%.1f", pd.getExperience()),
                "exp-required", (long) pd.getRequiredExp(),
                "str", pd.getEffectiveStr(),
                "dex", pd.getEffectiveDex(),
                "int", pd.getEffectiveIntel(),
                "hp", pd.getEffectiveHpStat(),
                "wis", pd.getEffectiveWis(),
                "club", pd.hasClub() ? pd.getClub() : clubNone,
                "exp-percent", (int) Math.floor(Math.max(0.0, Math.min(1.0, expRatio)) * 100),
                "exp-bar", ProgressBar.render(expRatio, barLength, barExpColor, barFilledChar, barEmptyColor, barEmptyChar));

        List<String> entries = uniquifyLines(lines);
        boolean fresh = state.board == null || state.objective == null;
        if (fresh) {
            state.board = Bukkit.getScoreboardManager().getNewScoreboard();
            state.objective = state.board.registerNewObjective("is-rpg", "dummy", scoreboardTitle);
            state.objective.setDisplaySlot(DisplaySlot.SIDEBAR);
            state.lastTitle = scoreboardTitle;
            state.lastEntries = List.of();
        } else if (!Objects.equals(state.lastTitle, scoreboardTitle)) {
            state.objective.setDisplayName(scoreboardTitle);
            state.lastTitle = scoreboardTitle;
        }

        if (!entries.equals(state.lastEntries)) {
            SidebarDiff diff = diffEntries(state.lastEntries, entries);
            for (String removed : diff.removals()) {
                state.board.resetScores(removed);
            }
            for (Map.Entry<String, Integer> entry : diff.updates().entrySet()) {
                state.objective.getScore(entry.getKey()).setScore(entry.getValue());
            }
            state.lastEntries = entries;
        }

        if (fresh || p.getScoreboard() != state.board) {
            p.setScoreboard(state.board);
        }
    }

    /** 사이드바는 같은 글자의 줄을 하나로 합치므로, 겹치면 보이지 않는 서식 코드를 덧붙여 구분한다. */
    @SuppressWarnings("deprecation")
    static List<String> uniquifyLines(List<String> lines) {
        Set<String> used = new HashSet<>(lines.size() * 2);
        List<String> result = new ArrayList<>(lines.size());
        for (String line : lines) {
            String entry = line;
            while (!used.add(entry)) entry += ChatColor.RESET;
            result.add(entry);
        }
        return List.copyOf(result);
    }

    /** 직전/다음 사이드바 줄 목록의 최소 변경분(삭제·점수 갱신)을 계산한다. */
    static SidebarDiff diffEntries(List<String> previous, List<String> next) {
        Map<String, Integer> prevScores = new HashMap<>(previous.size() * 2);
        int prevSize = previous.size();
        for (int i = 0; i < prevSize; i++) {
            prevScores.put(previous.get(i), prevSize - i);
        }

        Map<String, Integer> nextScores = new LinkedHashMap<>(next.size() * 2);
        int nextSize = next.size();
        for (int i = 0; i < nextSize; i++) {
            nextScores.put(next.get(i), nextSize - i);
        }

        List<String> removals = new ArrayList<>();
        for (String oldEntry : previous) {
            if (!nextScores.containsKey(oldEntry)) removals.add(oldEntry);
        }

        Map<String, Integer> updates = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> entry : nextScores.entrySet()) {
            Integer oldScore = prevScores.get(entry.getKey());
            if (!entry.getValue().equals(oldScore)) {
                updates.put(entry.getKey(), entry.getValue());
            }
        }
        return new SidebarDiff(removals, updates);
    }

    private void applyPermanentEffects(Player p) {
        // 리로스쿨 인증(로그인)이 끝나기 전에는, 또는 규칙에서 꺼져 있으면 발광 효과를 켜지 않는다.
        if (!GameplayConfig.glowingPlayers || !plugin.getAuthManager().isAuthenticated(p)) {
            if (p.hasPotionEffect(PotionEffectType.GLOWING)) {
                p.removePotionEffect(PotionEffectType.GLOWING);
            }
            return;
        }

        if (!p.hasPotionEffect(PotionEffectType.GLOWING)) {
            p.addPotionEffect(new PotionEffect(PotionEffectType.GLOWING, 999999, 0, false, false, false));
        }
    }

    @SuppressWarnings("deprecation")
    private void updateTabList(Player p, HudState state, int onlineCount, long msgVersion) {
        if (state.lastTabOnline == onlineCount && state.lastTabVersion == msgVersion) return;
        p.setPlayerListHeaderFooter(tabHeader, tabFooter);
        state.lastTabOnline = onlineCount;
        state.lastTabVersion = msgVersion;
    }
}
