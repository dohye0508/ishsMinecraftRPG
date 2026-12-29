package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import kr.ishs.raibit.ishsMinecraftRpg.festival.SchoolQuests;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;

public class QuestCommand implements CommandExecutor {
    private final SchoolQuests schoolQuests;

    public QuestCommand(SchoolQuests schoolQuests) {
        this.schoolQuests = schoolQuests;
    }

    // BetonQuest 오브젝티브 ID -> 표시용 이름
    // config.yml 의 quests 항목에서 읽는다. (코드 수정 없이 기획팀이 추가/수정 가능)
    // 키는 BetonQuest QuestPackages/default/main.yml 의 objectives 섹션 ID와 짝이 맞아야 한다.
    private static final Map<String, String> QUEST_NAMES = new LinkedHashMap<>();

    /** config.yml 의 quests 항목을 읽어 표시 이름 목록을 갱신합니다. */
    public static void loadQuestNames(FileConfiguration config) {
        QUEST_NAMES.clear();
        ConfigurationSection section = config.getConfigurationSection("quests");
        if (section == null) return;
        for (String objectiveId : section.getKeys(false)) {
            String displayName = section.getString(objectiveId);
            if (displayName != null && !displayName.isBlank()) {
                QUEST_NAMES.put(objectiveId, Messages.color(displayName));
            }
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player)) {
            Messages.send(sender, "common.players-only");
            return true;
        }
        Player p = (Player) sender;

        if (args.length != 0) {
            if (args.length == 2 && args[0].equals("추적")) schoolQuests.track(p, args[1]);
            else if (args.length == 1 && args[0].equals("해제")) schoolQuests.stopTracking(p);
            else p.sendMessage("/퀘스트 추적 <번호> 또는 /퀘스트 해제");
            return true;
        }

        Messages.send(p, "quest.header");
        var displayed = new HashSet<String>();
        boolean any = schoolQuests.showProgress(p, displayed);
        any |= schoolQuests.showSupplyGuide(p);
        if (Bukkit.getPluginManager().getPlugin("PlaceholderAPI") == null) {
            Messages.send(p, "quest.placeholderapi-missing");
        } else {
            for (Map.Entry<String, String> entry : QUEST_NAMES.entrySet()) {
                if (displayed.contains(entry.getKey())) continue;
                Integer left = objectiveLeft(p, entry.getKey());
                if (left == null || left <= 0) continue;
                any = true;
                Messages.send(p, "quest.entry", "name", entry.getValue(), "left", left);
            }
        }
        if (!any) {
            Messages.send(p, "quest.none");
        }
        Messages.send(p, "quest.footer");
        return true;
    }

    /** 진행 중인 BetonQuest 오브젝티브의 남은 횟수. 받지 않았거나 이미 끝났으면 null */
    public static Integer objectiveLeft(Player p, String objectiveId) {
        if (!Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI")) return null;
        String raw = me.clip.placeholderapi.PlaceholderAPI.setPlaceholders(p,
                "%betonquest_default:objective." + objectiveId + ".left%");
        return parseObjectiveLeft(raw);
    }

    /** 예외 할당 없이 자리표시자 응답을 정수로 파싱한다 (빈 값·미해석 %...%·오버플로 시 null). */
    public static Integer parseObjectiveLeft(String raw) {
        if (raw == null) return null;
        int start = 0;
        int end = raw.length();
        while (start < end && raw.charAt(start) <= ' ') start++;
        while (end > start && raw.charAt(end - 1) <= ' ') end--;
        if (start >= end || raw.charAt(start) == '%') return null;

        boolean negative = false;
        int i = start;
        char first = raw.charAt(i);
        if (first == '-') {
            negative = true;
            i++;
        } else if (first == '+') {
            i++;
        }
        if (i >= end) return null;

        int limit = negative ? Integer.MIN_VALUE : -Integer.MAX_VALUE;
        int multmin = limit / 10;
        int result = 0;
        while (i < end) {
            int digit = raw.charAt(i++) - '0';
            if (digit < 0 || digit > 9) return null;
            if (result < multmin) return null;
            result *= 10;
            if (result < limit + digit) return null;
            result -= digit;
        }
        return negative ? result : -result;
    }
}
