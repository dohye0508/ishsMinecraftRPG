package kr.ishs.raibit.ishsMinecraftRpg.config;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

/**
 * 플레이어에게 보이는 모든 문구. messages.yml 에서 읽는다. (기획팀이 코드 없이 수정 가능)
 *
 * <ul>
 *   <li>키는 점(.)으로 구분된 경로입니다. 예) {@code level-up.title}</li>
 *   <li>문구 안의 {@code {이름}} 은 코드가 넘겨주는 값으로 바뀝니다. 예) {@code {level}}</li>
 *   <li>색상은 {@code &} + 글자(예: {@code &c})로 씁니다.</li>
 *   <li>값이 목록(여러 줄)이면 {@link #send} 는 한 줄씩 보내고, {@link #get} 은 줄바꿈으로 이어 붙입니다.</li>
 * </ul>
 */
public final class Messages {

    private record Compiled(String single, List<String> lines, boolean hasPlaceholders) {}

    private Messages() {}

    private static volatile Map<String, Compiled> cache = Map.of();
    private static final AtomicLong VERSION = new AtomicLong();
    private static volatile Logger logger;
    private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

    public static void load(FileConfiguration cfg, Logger log) {
        Map<String, Compiled> compiled = new HashMap<>();
        if (cfg != null) {
            for (String key : cfg.getKeys(true)) {
                if (cfg.isConfigurationSection(key)) continue;
                List<String> lines;
                String single;
                if (cfg.isList(key)) {
                    List<String> raw = cfg.getStringList(key);
                    List<String> colored = new ArrayList<>(raw.size());
                    for (String line : raw) colored.add(color(line));
                    lines = List.copyOf(colored);
                    single = String.join("\n", lines);
                } else {
                    single = color(cfg.getString(key, key));
                    lines = List.of(single);
                }
                boolean hasPlaceholders = single.indexOf('{') >= 0 && single.indexOf('}') >= 0;
                compiled.put(key, new Compiled(single, lines, hasPlaceholders));
            }
        }
        cache = Map.copyOf(compiled);
        logger = log;
        WARNED.clear();
        VERSION.incrementAndGet();
    }

    /** 설정이 다시 읽힐 때마다 증가하는 버전 값 (캐시 무효화용). */
    public static long version() {
        return VERSION.get();
    }

    /**
     * 문구 하나. 목록이면 줄바꿈으로 이어 붙입니다.
     *
     * @param pairs 자리표시자 이름과 값을 번갈아 (예: "level", 5, "player", "도혜")
     */
    public static String get(String key, Object... pairs) {
        Compiled entry = cache.get(key);
        if (entry == null) {
            warnMissing(key);
            return key;
        }
        if (pairs.length == 0 || !entry.hasPlaceholders()) return entry.single();
        return replacePlaceholders(entry.single(), pairs);
    }

    /** 여러 줄 문구. 한 줄짜리 값이면 한 줄 목록으로 돌려줍니다. */
    public static List<String> list(String key, Object... pairs) {
        Compiled entry = cache.get(key);
        if (entry == null) {
            warnMissing(key);
            return List.of(key);
        }
        if (pairs.length == 0 || !entry.hasPlaceholders()) return entry.lines();
        List<String> src = entry.lines();
        List<String> out = new ArrayList<>(src.size());
        for (String line : src) {
            out.add(line.indexOf('{') >= 0 && line.indexOf('}') >= 0 ? replacePlaceholders(line, pairs) : line);
        }
        return out;
    }

    /** 문구를 대상에게 보냅니다. 목록이면 한 줄씩 보냅니다. */
    public static void send(CommandSender to, String key, Object... pairs) {
        for (String line : list(key, pairs)) to.sendMessage(line);
    }

    /** 문구를 접속한 모든 플레이어에게 방송합니다. */
    @SuppressWarnings("deprecation")
    public static void broadcast(String key, Object... pairs) {
        for (String line : list(key, pairs)) Bukkit.broadcastMessage(line);
    }

    /**
     * 다른 설정 파일에서 읽은 문구 템플릿에 색상과 자리표시자를 적용합니다.
     * 색상 코드를 먼저 변환하므로, 자리표시자 값에 들어 있는 &amp; 는 색상으로 해석되지 않습니다.
     */
    public static String apply(String template, Object... pairs) {
        String text = color(template);
        return pairs.length == 0 ? text : replacePlaceholders(text, pairs);
    }

    private static String replacePlaceholders(String text, Object... pairs) {
        String out = text;
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            String token = "{" + pairs[i] + "}";
            if (out.indexOf(token) < 0) continue;
            Object value = pairs[i + 1];
            out = out.replace(token, value == null ? "" : String.valueOf(value));
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    public static String color(String text) {
        return ChatColor.translateAlternateColorCodes('&', text == null ? "" : text);
    }

    private static void warnMissing(String key) {
        if (logger != null && WARNED.add(key)) {
            logger.warning("[messages.yml] '" + key + "' 문구가 없습니다. 키 이름이 그대로 표시됩니다.");
        }
    }
}
