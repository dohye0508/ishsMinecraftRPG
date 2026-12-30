package kr.ishs.raibit.ishsMinecraftRpg.manage;

import kr.ishs.raibit.ishsMinecraftRpg.config.Messages;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.logging.Logger;

/** live-commands.yml 의 명령어를 서버가 켜진 채로 넣고 뺀다 */
public final class LiveCommands {
    private static final String PREFIX = "ishslive";

    private final Logger log;
    private final List<Entry> registered = new ArrayList<>();

    public LiveCommands(Logger log) {
        this.log = log;
    }

    /** @return 등록한 명령어 수 */
    public int load(FileConfiguration config) {
        List<LiveCommand> wanted = new ArrayList<>();
        ConfigurationSection section = config.getConfigurationSection("commands");
        if (section != null) {
            for (String name : section.getKeys(false)) {
                try {
                    wanted.add(LiveCommand.read(name, section.getConfigurationSection(name)));
                } catch (IllegalArgumentException e) {
                    log.warning("[live-commands.yml] " + name + ": " + e.getMessage());
                }
            }
        }
        if (registered.stream().map(e -> e.spec).toList().equals(wanted)) return registered.size();
        clear();
        CommandMap map = Bukkit.getCommandMap();
        for (LiveCommand spec : wanted) {
            if (map.getCommand(spec.name()) != null) {
                log.warning("[live-commands.yml] /" + spec.name() + " 은(는) 이미 있는 명령어라 넣지 않았습니다");
                continue;
            }
            List<String> free = new ArrayList<>();
            for (String alias : spec.aliases()) {
                if (map.getCommand(alias) == null) free.add(alias);
                else log.warning("[live-commands.yml] /" + spec.name() + " 의 다른 이름 " + alias + " 은(는) 이미 있는 명령어라 뺐습니다");
            }
            Entry entry = new Entry(spec, free);
            map.register(PREFIX, entry);
            registered.add(entry);
        }
        for (Player p : Bukkit.getOnlinePlayers()) p.updateCommands();
        return registered.size();
    }

    public void clear() {
        CommandMap map = Bukkit.getCommandMap();
        for (Entry entry : registered) {
            entry.unregister(map);
            List<String> names = new ArrayList<>(entry.names);
            names.add(entry.getName());
            for (String name : names) {
                map.getKnownCommands().remove(name, entry);
                map.getKnownCommands().remove(PREFIX + ":" + name, entry);
            }
        }
        registered.clear();
    }

    private static final class Entry extends Command {
        private final LiveCommand spec;
        private final List<String> names;
        private final Map<UUID, Long> readyAt = new HashMap<>();

        Entry(LiveCommand spec, List<String> aliases) {
            super(spec.name(), spec.description(), spec.usage(), aliases);
            this.spec = spec;
            this.names = List.copyOf(aliases);
            if (!spec.forEveryone()) setPermission(spec.permission());
        }

        @Override
        public boolean execute(@NotNull CommandSender sender, @NotNull String label, @NotNull String[] args) {
            if (!spec.forEveryone() && !sender.hasPermission(spec.permission())) {
                Messages.send(sender, "common.no-permission");
                return true;
            }
            Player player = sender instanceof Player p ? p : null;
            if (player == null && spec.playerOnly()) {
                Messages.send(sender, "common.players-only");
                return true;
            }
            if (args.length < spec.needs()) {
                Messages.send(sender, "live-command.usage", "usage", spec.usage());
                return true;
            }
            String unsafe = spec.unsafe(args);
            if (unsafe != null) {
                Messages.send(sender, "live-command.unsafe");
                return true;
            }
            if (player != null && spec.cooldown() > 0) {
                long now = System.currentTimeMillis();
                long left = readyAt.getOrDefault(player.getUniqueId(), 0L) - now;
                if (left > 0) {
                    Messages.send(sender, "live-command.cooldown", "seconds", (left + 999) / 1000);
                    return true;
                }
                readyAt.values().removeIf(at -> at <= now);
                readyAt.put(player.getUniqueId(), now + spec.cooldown() * 1000L);
            }
            for (LiveCommand.Step step : spec.steps()) {
                String text = LiveCommand.fill(step.text(), sender.getName(), args);
                switch (step.kind()) {
                    case MESSAGE -> sender.sendMessage(LiveCommand.fill(color(step.text()), sender.getName(), args));
                    case BROADCAST -> Bukkit.broadcastMessage(LiveCommand.fill(color(step.text()), sender.getName(), args));
                    case CONSOLE -> Bukkit.dispatchCommand(Bukkit.getConsoleSender(), text);
                    case PLAYER -> { if (player != null) player.performCommand(text); }
                }
            }
            return true;
        }

        private static String color(String text) {
            return ChatColor.translateAlternateColorCodes('&', text);
        }
    }
}
