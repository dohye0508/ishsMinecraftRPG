package kr.ishs.raibit.ishsMinecraftRpg.manage;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** live-commands.yml 에 적은 명령어 하나 */
public record LiveCommand(String name, String description, List<String> aliases, String permission, int cooldown,
                          boolean playerOnly, int needs, List<Step> steps) {

    public enum Kind { MESSAGE, BROADCAST, CONSOLE, PLAYER }

    public record Step(Kind kind, String text) {}

    /** 누구나 쓸 수 있는 명령어의 permission 값 */
    public static final String EVERYONE = "everyone";
    /** 적지 않았을 때: 관리자만 */
    public static final String OP = "ishsrpg.live.admin";

    private static final Pattern NAME = Pattern.compile("[0-9A-Za-z가-힣_-]{1,32}");
    private static final Pattern SLOT = Pattern.compile("\\{(player|args|[1-9])}");
    /** 플레이어가 적은 값 중 명령어에 넣어도 되는 것. @a 같은 대상 선택자, NBT, 따옴표를 막는다 */
    private static final Pattern SAFE = Pattern.compile("[0-9A-Za-z가-힣ㄱ-ㅎㅏ-ㅣ_.:~+-]*");

    public static LiveCommand read(String name, ConfigurationSection c) {
        if (!NAME.matcher(name).matches()) throw new IllegalArgumentException("이름에는 한글, 영문, 숫자, _ , - 만 쓸 수 있습니다");
        if (c == null) throw new IllegalArgumentException("내용이 없습니다");
        List<String> aliases = c.getStringList("aliases").stream().map(a -> a.toLowerCase(Locale.ROOT)).toList();
        for (String alias : aliases) if (!NAME.matcher(alias).matches()) throw new IllegalArgumentException("쓸 수 없는 다른 이름: " + alias);
        List<Step> steps = new ArrayList<>();
        int needs = 0;
        for (String line : c.getStringList("run")) {
            int colon = line.indexOf(':');
            Kind kind;
            try {
                kind = Kind.valueOf(line.substring(0, Math.max(0, colon)).trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException("run 은 message:, broadcast:, console:, player: 중 하나로 시작해야 합니다: " + line);
            }
            String text = line.substring(colon + 1).strip();
            if ((kind == Kind.CONSOLE || kind == Kind.PLAYER) && text.startsWith("/")) text = text.substring(1);
            if (text.isEmpty() && kind != Kind.MESSAGE) throw new IllegalArgumentException("내용이 빈 줄이 있습니다: " + line);
            Matcher m = SLOT.matcher(text);
            while (m.find()) if (Character.isDigit(m.group(1).charAt(0))) needs = Math.max(needs, m.group(1).charAt(0) - '0');
            steps.add(new Step(kind, text));
        }
        if (steps.isEmpty()) throw new IllegalArgumentException("run 에 할 일을 적어야 합니다");
        String permission = c.getString("permission", "op").trim();
        if (permission.equalsIgnoreCase("op") || permission.isEmpty()) permission = OP;
        boolean playerOnly = c.getBoolean("player-only", steps.stream().anyMatch(s -> s.kind() == Kind.PLAYER));
        return new LiveCommand(name.toLowerCase(Locale.ROOT), c.getString("description", ""), aliases, permission,
                Math.max(0, c.getInt("cooldown", 0)), playerOnly, needs, List.copyOf(steps));
    }

    public boolean forEveryone() {
        return EVERYONE.equalsIgnoreCase(permission);
    }

    /** 명령어에 넣을 수 없는 글자가 든 입력. 없으면 null */
    public String unsafe(String[] args) {
        boolean runs = steps.stream().anyMatch(s -> (s.kind() == Kind.CONSOLE || s.kind() == Kind.PLAYER) && SLOT.matcher(s.text()).find());
        if (runs) for (String arg : args) if (!SAFE.matcher(arg).matches()) return arg;
        return null;
    }

    public static String fill(String text, String player, String[] args) {
        return SLOT.matcher(text).replaceAll(m -> Matcher.quoteReplacement(switch (m.group(1)) {
            case "player" -> player;
            case "args" -> String.join(" ", args);
            default -> {
                int i = m.group(1).charAt(0) - '1';
                yield i < args.length ? args[i] : "";
            }
        }));
    }

    public String usage() {
        StringBuilder text = new StringBuilder("/" + name);
        for (int i = 1; i <= needs; i++) text.append(" <값").append(needs > 1 ? String.valueOf(i) : "").append('>');
        return text.toString();
    }
}
