package kr.ishs.raibit.ishsMinecraftRpg.manage;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import kr.ishs.raibit.ishsMinecraftRpg.ReloadCommand;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * 서버를 켠 채로 설정을 고친다. /설정 명령어와 관리 포트({@link ManageServer})가 같은 길을 쓴다:
 * 형식 확인, 백업, 저장, 적용. 적용하지 못하면 파일을 되돌리고 전 설정으로 다시 적용한다.
 */
public final class Manage implements TabExecutor {
    private final IshsMinecraftRpg plugin;
    private final ReloadCommand reload;
    private final ConfigFiles files;
    private final ManageServer server;

    public Manage(IshsMinecraftRpg plugin, ReloadCommand reload) {
        this.plugin = plugin;
        this.reload = reload;
        Path data = plugin.getDataFolder().toPath().toAbsolutePath();
        Path root = data.getParent().getParent();
        files = new ConfigFiles(root, data.resolve("state/config-backups"));
        server = new ManageServer(plugin, this, root, data.resolve("state/manage-token.txt"));
    }

    public ConfigFiles files() {
        return files;
    }

    public void configure(ConfigurationSection config) {
        server.configure(config);
    }

    public void shutdown() {
        server.shutdown();
    }

    /** 읽을 수 없는 설정 파일이 있으면 {@link IllegalArgumentException}. 그대로 적용하면 그 파일이 기본값으로 바뀐다 */
    public void requireReadable() {
        try {
            Map<String, String> broken = files.broken();
            if (!broken.isEmpty()) {
                var first = broken.entrySet().iterator().next();
                throw new IllegalArgumentException(first.getKey() + " 을(를) 읽을 수 없어 아무것도 바꾸지 않았습니다. " + first.getValue());
            }
        } catch (IOException e) {
            throw new IllegalArgumentException("설정 파일을 읽지 못했습니다: " + e.getMessage(), e);
        }
    }

    /** 파일을 바꾸고 바로 적용한다. 서버 스레드에서만 부른다. @return 적용하며 나온 말 */
    List<String> change(String name, String text) throws IOException {
        boolean created = !files.exists(name);
        files.write(name, text);
        try {
            return apply(name);
        } catch (RuntimeException e) {
            files.cancel(name, created);
            try {
                apply(name);
            } catch (RuntimeException again) {
                plugin.getLogger().severe("[관리] 전 설정으로 되돌리지 못했습니다: " + again);
            }
            throw new IllegalArgumentException("적용하지 못해 파일을 되돌렸습니다. " + e.getMessage(), e);
        }
    }

    List<String> undo(String name) throws IOException {
        String stamp = files.undo(name);
        List<String> said = new ArrayList<>();
        said.add(ConfigFiles.fullName(name) + " 을(를) " + stamp + " 에 백업한 내용으로 되돌렸습니다.");
        try {
            said.addAll(apply(name));
        } catch (RuntimeException e) {
            files.undo(name);
            throw new IllegalArgumentException("백업한 내용을 적용하지 못해 그대로 두었습니다. " + e.getMessage(), e);
        }
        return said;
    }

    /** @return 실행하며 나온 말. 늦게 나오는 말은 나중에 이 목록에 더해진다 */
    private List<String> apply(String name) {
        return switch (ConfigFiles.reloadFor(name)) {
            case PLUGIN -> reloadPlugin(shortName(ConfigFiles.fullName(name)));
            case BETONQUEST -> run("bq reload");
            case MYTHICMOBS -> run("mm reload");
            case PAPER -> run("paper reload");
        };
    }

    /** @param changed 고친 파일. null 이면 /설정리로드 처럼 모두 다시 읽는다 */
    List<String> reloadPlugin(String changed) {
        long start = System.nanoTime();
        int npcs = reload.apply(changed);
        return List.of("설정을 적용했습니다. (" + (npcs >= 0 ? "NPC " + npcs + "명, " : "") + (System.nanoTime() - start) / 1_000_000 + "ms)");
    }

    /** 콘솔 권한으로 명령어를 실행한다. 서버 스레드에서만 부른다 */
    List<String> run(String command) {
        List<String> said = Collections.synchronizedList(new ArrayList<>());
        CommandSender sender = Bukkit.createCommandSender(message -> said.add(plain(message)));
        if (!Bukkit.dispatchCommand(sender, command)) said.add("없는 명령어입니다: " + command);
        return said;
    }

    private static String plain(Component message) {
        return ChatColor.stripColor(PlainTextComponentSerializer.plainText().serialize(message));
    }

    // ---------------------------------------------------------------- /설정

    @Override
    public boolean onCommand(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        String action = args.length == 0 ? "" : args[0];
        try {
            if (action.equals("목록")) {
                files.list().forEach(name -> sender.sendMessage("§7- §f" + shortName(name)));
            } else if (action.equals("보기") && args.length >= 3) {
                Object value = YamlEdit.get(files.read(args[1]), args[2]);
                if (value instanceof Map<?, ?> map) {
                    map.forEach((k, v) -> sender.sendMessage("§e" + args[2] + "." + k + "§7: §f" + (v instanceof Map ? "{…}" : v)));
                } else {
                    sender.sendMessage("§e" + args[2] + "§7: §f" + value);
                }
            } else if (action.equals("변경") && args.length >= 4) {
                String text = files.read(args[1]);
                Object before = YamlEdit.get(text, args[2]);
                List<String> said = change(args[1], YamlEdit.set(text, args[2], String.join(" ", Arrays.copyOfRange(args, 3, args.length))));
                sender.sendMessage("§e" + args[2] + "§7: §f" + before + " §7→ §a" + YamlEdit.get(files.read(args[1]), args[2]));
                said.forEach(line -> sender.sendMessage("§7" + line));
                audit(sender.getName(), "변경 " + args[1] + " " + args[2]);
            } else if (action.equals("되돌리기") && args.length == 2) {
                undo(args[1]).forEach(line -> sender.sendMessage("§7" + line));
                audit(sender.getName(), "되돌리기 " + args[1]);
            } else {
                sender.sendMessage("§e/설정 목록 §7- 고칠 수 있는 파일");
                sender.sendMessage("§e/설정 보기 <파일> <항목> §7- 예) /설정 보기 plans.yml guide");
                sender.sendMessage("§e/설정 변경 <파일> <항목> <값> §7- 바꾸고 바로 적용");
                sender.sendMessage("§e/설정 되돌리기 <파일> §7- 마지막으로 바꾸기 전으로");
            }
        } catch (IllegalArgumentException e) {
            sender.sendMessage("§c" + e.getMessage());
        } catch (IOException e) {
            sender.sendMessage("§c파일을 다루지 못했습니다: " + e.getMessage());
        }
        return true;
    }

    void audit(String who, String what) {
        plugin.getLogger().info("[관리] " + who + ": " + what);
    }

    private static String shortName(String name) {
        return name.startsWith(ConfigFiles.OWN) ? name.substring(ConfigFiles.OWN.length()) : name;
    }

    @Override
    public List<String> onTabComplete(@NotNull CommandSender sender, @NotNull Command command, @NotNull String label, @NotNull String[] args) {
        if (!sender.hasPermission("ishsrpg.manage.admin")) return List.of();
        String typed = args[args.length - 1];
        try {
            if (args.length == 1) return startingWith(List.of("목록", "보기", "변경", "되돌리기"), typed);
            if (args.length == 2) return startingWith(files.list().stream().map(Manage::shortName).toList(), typed);
            if (args.length == 3 && !args[0].equals("되돌리기")) {
                int dot = typed.lastIndexOf('.');
                String parent = dot < 0 ? "" : typed.substring(0, dot);
                String text = files.read(args[1]);
                Object under = parent.isEmpty() ? YamlEdit.parse(text) : YamlEdit.get(text, parent);
                if (under instanceof Map<?, ?> map) {
                    return startingWith(map.keySet().stream().map(k -> parent.isEmpty() ? "" + k : parent + "." + k).toList(), typed);
                }
            }
            if (args.length == 4 && args[0].equals("변경")) return List.of(String.valueOf(YamlEdit.get(files.read(args[1]), args[2])));
        } catch (IllegalArgumentException | IOException ignored) {
            // 아직 다 적지 않은 파일이나 항목
        }
        return List.of();
    }

    private static List<String> startingWith(List<String> all, String typed) {
        return all.stream().filter(s -> s.startsWith(typed)).toList();
    }
}
