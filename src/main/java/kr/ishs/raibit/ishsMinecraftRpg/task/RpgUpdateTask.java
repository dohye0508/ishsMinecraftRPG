package kr.ishs.raibit.ishsMinecraftRpg.task;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.auth.PlayerAuthData;
import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.GameplayConfig;
import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.FestivalSiege;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerData;
import kr.ishs.raibit.ishsMinecraftRpg.player.PlayerManager;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;
import org.bukkit.scoreboard.Criteria;
import org.bukkit.scoreboard.DisplaySlot;
import org.bukkit.scoreboard.Objective;
import org.bukkit.scoreboard.Score;
import org.bukkit.scoreboard.Scoreboard;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 1초마다 플레이어별 사이드바(동아리와 진행 중인 퀘스트), 발광 효과, Tab 목록을 갱신하고, 정해진 간격마다 체력을 채운다.
 * 사이드바/Tab 문구와 줄 구성은 messages.yml 에서 온다.
 * (동아리 랭킹은 사이드바가 아니라 월드 랭킹판. ranking 패키지 참고)
 */
public class RpgUpdateTask implements Runnable {

    /** 사이드바에 보이는 최대 줄 수 */
    private static final int MAX_LINES = 15;

    /** 플레이어에게 마지막으로 보낸 화면. 바뀐 부분만 다시 보낸다. */
    private static final class HudState {
        Scoreboard board;
        Objective objective;
        Component lastTitle;
        List<Component> lastLines = List.of();
        int lastTabOnline = -1;
        long lastTabVersion = -1L;
        String lastTabName;
        int tabEntity = -1;
    }

    private final IshsMinecraftRpg plugin;
    private final Map<UUID, HudState> hudStates = new HashMap<>();

    /** 마지막 자동 회복 뒤로 지난 시간(초) */
    private int sinceRegen;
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
        boolean regen = GameplayConfig.regenSeconds > 0 && ++sinceRegen >= GameplayConfig.regenSeconds;
        if (regen) sinceRegen = 0;

        Set<UUID> onlineUuids = hudStates.size() > onlineCount ? new HashSet<>(onlineCount * 2) : null;
        for (Player p : online) {
            UUID uuid = p.getUniqueId();
            if (onlineUuids != null) onlineUuids.add(uuid);
            HudState state = hudStates.computeIfAbsent(uuid, k -> new HudState());
            updateScoreboard(p, state);
            applyPermanentEffects(p);
            if (regen) plugin.getStatManager().regenerate(p);
            updateTabList(p, state, onlineCount, msgVersion);
            updateTabName(p, state);
        }
        if (onlineUuids != null) {
            hudStates.keySet().removeIf(id -> !onlineUuids.contains(id));
        }
    }

    private void refreshTemplates(long msgVersion, int onlineCount) {
        if (cachedTabOnline == onlineCount && cachedTabVersion == msgVersion) return;
        cachedTabOnline = onlineCount;
        cachedTabVersion = msgVersion;
        tabHeader = String.join("\n", Messages.list("tab.header", "online", onlineCount));
        tabFooter = String.join("\n", Messages.list("tab.footer", "online", onlineCount));
    }

    private void updateScoreboard(Player p, HudState state) {
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        if (pd == null) return;

        List<Component> lines = plugin.getAuthManager().isAuthenticated(p)
                ? plugin.festival().quests.sidebar(p, MAX_LINES) : List.of();
        if (lines.isEmpty()) lines = List.of(text(Messages.get("scoreboard.quest-none")));
        Component title = title(pd);

        boolean fresh = state.board == null;
        if (fresh) {
            state.board = Bukkit.getScoreboardManager().getNewScoreboard();
            state.objective = state.board.registerNewObjective("is-rpg", Criteria.DUMMY, title);
        } else if (!title.equals(state.lastTitle)) state.objective.displayName(title);
        state.lastTitle = title;
        DisplaySlot slot = plugin.festival().broadcast.active(p) ? null : DisplaySlot.SIDEBAR;
        if (state.objective.getDisplaySlot() != slot) state.objective.setDisplaySlot(slot);

        // 줄마다 이름이 다른 점수를 만들고, 화면에는 그 이름 대신 문구를 보여 준다 (같은 문구의 줄도 합쳐지지 않는다)
        List<Component> before = state.lastLines;
        for (int i = 0; i < lines.size(); i++) {
            Score score = state.objective.getScore("line" + i);
            if (i >= before.size() || lines.size() != before.size()) score.setScore(lines.size() - i);
            if (i >= before.size() || !lines.get(i).equals(before.get(i))) score.customName(lines.get(i));
        }
        for (int i = lines.size(); i < before.size(); i++) state.board.resetScores("line" + i);
        state.lastLines = List.copyOf(lines);

        if (fresh || p.getScoreboard() != state.board) p.setScoreboard(state.board);
    }

    private static Component text(String line) {
        return LegacyComponentSerializer.legacySection().deserialize(line);
    }

    /** 사이드바 맨 위 가운데: 동아리 색으로 쓴 동아리 이름 */
    private static Component title(PlayerData pd) {
        if (!pd.hasClub()) return text(Messages.get("scoreboard.title-none"));
        return Component.text().color(FestivalSiege.color(pd.getClub()))
                .append(text(Messages.get("scoreboard.title", "club", pd.getClub()))).build();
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

    /**
     * Tab 목록의 이름 앞에 동아리를 붙인다. 인증 전에는 원래 닉네임 그대로 둔다.
     * Tab 목록은 인증하지 않은 접속자에게도 보이므로 학번과 실명은 넣지 않는다.
     */
    private void updateTabName(Player p, HudState state) {
        PlayerAuthData auth = plugin.getAuthManager().getAuthData(p);
        PlayerData pd = PlayerManager.getInstance().getPlayerData(p.getUniqueId());
        String name = auth == null || pd == null ? null : tabName(p.getName(), auth.isStudent(), pd.getClub());
        // 다시 접속하면 이름이 처음으로 돌아가 있으므로 접속마다 새로 넣는다
        if (state.tabEntity == p.getEntityId() && Objects.equals(name, state.lastTabName)) return;
        p.playerListName(name == null ? null : text(name));
        state.tabEntity = p.getEntityId();
        state.lastTabName = name;
    }

    static String tabName(String player, boolean student, String clubId) {
        return student ? Messages.get("tab.name-student", "player", player, "club", ClubConfig.label(clubId))
                : Messages.get("tab.name-teacher", "player", player);
    }

    @SuppressWarnings("deprecation")
    private void updateTabList(Player p, HudState state, int onlineCount, long msgVersion) {
        if (state.lastTabOnline == onlineCount && state.lastTabVersion == msgVersion) return;
        p.setPlayerListHeaderFooter(tabHeader, tabFooter);
        state.lastTabOnline = onlineCount;
        state.lastTabVersion = msgVersion;
    }
}
