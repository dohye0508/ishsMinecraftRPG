package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.IshsMinecraftRpg;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

public class PlayerManager {
    private static final PlayerManager instance = new PlayerManager();
    private static final long PRELOAD_TTL_MS = 60_000L;
    private static final int MAX_PRELOADED = 64;

    private record PreloadedEntry(PlayerData data, long expiresAtMs) {}

    private final Map<UUID, PlayerData> playerDataMap = new ConcurrentHashMap<>();
    private final Map<UUID, PreloadedEntry> preloaded = new ConcurrentHashMap<>();
    private final Map<UUID, String> pendingYaml = new ConcurrentHashMap<>();
    private final Object ioLock = new Object();
    private ExecutorService saveExecutor;
    private volatile File dataFolderOverride;

    private PlayerManager() {}

    public static PlayerManager getInstance() {
        return instance;
    }

    void setDataFolderForTesting(File dir) {
        this.dataFolderOverride = dir;
    }

    void resetForTesting() {
        saveAll();
        playerDataMap.clear();
        preloaded.clear();
        pendingYaml.clear();
        dataFolderOverride = null;
    }

    private File userDataDir() {
        File base = dataFolderOverride != null
                ? dataFolderOverride
                : IshsMinecraftRpg.getPlugin(IshsMinecraftRpg.class).getDataFolder();
        return new File(base, "userdata");
    }

    private synchronized ExecutorService executor() {
        if (saveExecutor == null || saveExecutor.isShutdown()) {
            saveExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "ishsrpg-player-io");
                t.setDaemon(true);
                return t;
            });
        }
        return saveExecutor;
    }

    private PlayerData readPlayerData(UUID uuid) {
        PlayerData data = new PlayerData(uuid);
        String pending = pendingYaml.get(uuid);
        if (pending != null) {
            YamlConfiguration config = new YamlConfiguration();
            try {
                config.loadFromString(pending);
                data.loadFromYaml(config);
                return data;
            } catch (InvalidConfigurationException e) {
                Logger.getLogger("ishsMinecraftRpg").warning("메모리 플레이어 데이터 복원 실패 (" + uuid + "): " + e.getMessage());
            }
        }
        File file = new File(userDataDir(), uuid.toString() + ".yml");
        if (file.exists()) {
            YamlConfiguration config = YamlConfiguration.loadConfiguration(file);
            data.loadFromYaml(config);
        }
        return data;
    }

    /** AsyncPlayerPreLoginEvent 등 비동기 스레드에서 플레이어 데이터를 미리 읽어 메인 스레드 블로킹을 없앤다. */
    public void preloadPlayer(UUID uuid) {
        if (uuid == null || playerDataMap.containsKey(uuid)) return;
        long now = System.currentTimeMillis();
        if (preloaded.size() > MAX_PRELOADED) {
            preloaded.entrySet().removeIf(e -> e.getValue().expiresAtMs() <= now);
        }
        PlayerData data = readPlayerData(uuid);
        preloaded.put(uuid, new PreloadedEntry(data, now + PRELOAD_TTL_MS));
    }

    public void loadPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        if (playerDataMap.containsKey(uuid)) return;
        PreloadedEntry entry = preloaded.remove(uuid);
        PlayerData data = (entry != null && entry.expiresAtMs() > System.currentTimeMillis())
                ? entry.data()
                : readPlayerData(uuid);
        playerDataMap.put(uuid, data);
    }

    public void unloadPlayer(Player player) {
        UUID uuid = player.getUniqueId();
        PlayerData data = playerDataMap.get(uuid);
        if (data != null) {
            savePlayerData(uuid, data);
            playerDataMap.remove(uuid, data);
        }
    }

    public void savePlayerData(UUID uuid, PlayerData data) {
        String yamlText = serialize(data);
        pendingYaml.put(uuid, yamlText);
        executor().execute(() -> flushEntry(uuid, yamlText));
    }

    private String serialize(PlayerData data) {
        YamlConfiguration config = new YamlConfiguration();
        data.saveToYaml(config);
        return config.saveToString();
    }

    private void flushEntry(UUID uuid, String yamlText) {
        synchronized (ioLock) {
            String latest = pendingYaml.get(uuid);
            if (!yamlText.equals(latest)) return;
            try {
                writeAtomic(uuid, yamlText);
                pendingYaml.remove(uuid, yamlText);
            } catch (IOException e) {
                Logger.getLogger("ishsMinecraftRpg").warning("플레이어 데이터를 저장하지 못했습니다 (" + uuid + "): " + e.getMessage());
            }
        }
    }

    private void writeAtomic(UUID uuid, String yamlText) throws IOException {
        File dir = userDataDir();
        Files.createDirectories(dir.toPath());
        Path target = new File(dir, uuid.toString() + ".yml").toPath();
        Path temp = new File(dir, uuid.toString() + ".yml.tmp").toPath();
        Files.writeString(temp, yamlText, StandardCharsets.UTF_8);
        try {
            Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public void saveAll() {
        for (Map.Entry<UUID, PlayerData> entry : playerDataMap.entrySet()) {
            pendingYaml.put(entry.getKey(), serialize(entry.getValue()));
        }
        ExecutorService exec;
        synchronized (this) {
            exec = saveExecutor;
            saveExecutor = null;
        }
        if (exec != null) {
            exec.shutdown();
            try {
                exec.awaitTermination(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        for (Map.Entry<UUID, String> entry : pendingYaml.entrySet()) {
            flushEntry(entry.getKey(), entry.getValue());
        }
    }

    public PlayerData getPlayerData(Player player) {
        return playerDataMap.get(player.getUniqueId());
    }

    public PlayerData getPlayerData(UUID uuid) {
        return playerDataMap.get(uuid);
    }
}
