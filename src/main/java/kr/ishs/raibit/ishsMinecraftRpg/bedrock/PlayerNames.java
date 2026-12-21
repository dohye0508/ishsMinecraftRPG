package kr.ishs.raibit.ishsMinecraftRpg.bedrock;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

/**
 * 관리자 명령에서 플레이어 이름을 찾는 규칙.
 *
 * <p>베드락 플레이어는 이름 앞에 '.'(Floodgate 기본값), 교육용 에디션 플레이어는 '+'(EduFloodgate 기본값)가 붙는다.
 * 관리자가 접두사를 빼고 입력해도 찾을 수 있도록, 정확히 일치하는 이름이 없으면 접두사를 뗀 이름으로 한 번 더 찾는다.
 * 후보가 둘 이상이면(예: 자바의 Steve 가 없고 .Steve 와 +Steve 가 함께 있으면) 잘못 고르지 않도록 찾지 않는다.</p>
 *
 * <p>서버 없이 테스트할 수 있도록 Bukkit 에 의존하지 않는다.</p>
 */
public final class PlayerNames {

    private PlayerNames() {}

    /**
     * @param input    관리자가 입력한 이름
     * @param online   접속 중인 플레이어 이름들
     * @param prefixes 베드락/교육용 이름 접두사들 (예: ".", "+")
     * @return 찾은 플레이어 이름, 없거나 애매하면 null
     */
    public static String resolve(String input, Collection<String> online, Collection<String> prefixes) {
        if (input == null || input.isBlank()) return null;
        String want = input.trim();
        for (String name : online) {
            if (name.equalsIgnoreCase(want)) return name;
        }
        String bare = strip(want, prefixes).toLowerCase(Locale.ROOT);
        List<String> matches = new ArrayList<>();
        for (String name : online) {
            if (strip(name, prefixes).toLowerCase(Locale.ROOT).equals(bare)) matches.add(name);
        }
        return matches.size() == 1 ? matches.get(0) : null;
    }

    /** 이름 앞의 접두사 하나를 뗀다 (없으면 그대로) */
    public static String strip(String name, Collection<String> prefixes) {
        for (String p : prefixes) {
            if (p != null && !p.isEmpty() && name.startsWith(p) && name.length() > p.length()) {
                return name.substring(p.length());
            }
        }
        return name;
    }

    /** Tab 자동완성: 입력한 글자로 시작하는 이름 (접두사를 빼고 입력해도 맞춘다) */
    public static List<String> complete(String typed, Collection<String> online, Collection<String> prefixes) {
        String t = typed == null ? "" : typed.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String name : online) {
            String lower = name.toLowerCase(Locale.ROOT);
            if (lower.startsWith(t) || strip(name, prefixes).toLowerCase(Locale.ROOT).startsWith(t)) out.add(name);
        }
        return out;
    }
}
