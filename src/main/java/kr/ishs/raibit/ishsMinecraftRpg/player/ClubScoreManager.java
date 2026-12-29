package kr.ishs.raibit.ishsMinecraftRpg.player;

import kr.ishs.raibit.ishsMinecraftRpg.config.ClubConfig;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;

/**
 * 동아리 점수. 어떤 동아리가 있는지는 clubs.yml(ClubConfig)이 정하고, 여기서는 점수만 보관한다.
 * 점수는 서버를 껐다 켜도 남도록 플러그인 폴더의 club-scores.yml 에 저장한다.
 * (점수를 올리는 건 관리자 명령 /동아리점수 뿐이고, 자동으로 쌓이는 규칙은 아직 없다)
 */
public class ClubScoreManager {
    private static final ClubScoreManager instance = new ClubScoreManager();

    private record Snapshot(long seq, File target, Map<String, Integer> scores) {}

    private final Map<String, Integer> clubScores = new ConcurrentHashMap<>();
    private final Object ioLock = new Object();
    private final AtomicLong seq = new AtomicLong();
    private long writtenSeq = -1L;
    private volatile boolean asyncSaves;
    private volatile Logger asyncLogger;
    private ExecutorService saveExecutor;
    private final AtomicReference<Snapshot> pendingSnapshot = new AtomicReference<>();
    private final AtomicBoolean saveScheduled = new AtomicBoolean();
    private volatile File file;

    private ClubScoreManager() {}

    public static ClubScoreManager getInstance() {
        return instance;
    }

    public synchronized void enableAsyncSaves(Logger logger) {
        this.asyncLogger = logger;
        if (saveExecutor == null || saveExecutor.isShutdown()) {
            saveExecutor = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "ishsrpg-club-score-io");
                t.setDaemon(true);
                return t;
            });
        }
        this.asyncSaves = true;
    }

    public void flushAndClose() {
        ExecutorService exec;
        synchronized (this) {
            asyncSaves = false;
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
        flush();
    }

    void flush() {
        synchronized (ioLock) {
            Snapshot snap = pendingSnapshot.getAndSet(null);
            if (snap != null && snap.seq() > writtenSeq && snap.target() != null) {
                writeSnapshot(snap);
                writtenSeq = snap.seq();
            }
        }
    }

    public int getScore(String club) {
        return club == null ? 0 : clubScores.getOrDefault(club.toUpperCase(Locale.ROOT), 0);
    }

    /** 점수를 amount 만큼 더한다. (음수면 뺀다) 없는 동아리면 false */
    public boolean addScore(String club, int amount) {
        ClubConfig.Club def = ClubConfig.get(club);
        if (def == null) return false;
        clubScores.merge(def.id, amount, Integer::sum);
        save();
        return true;
    }

    /** 점수를 정확히 value 로 맞춘다. 없는 동아리면 false */
    public boolean setScore(String club, int value) {
        ClubConfig.Club def = ClubConfig.get(club);
        if (def == null) return false;
        clubScores.put(def.id, value);
        save();
        return true;
    }

    /** 한 동아리 점수를 0점으로. 없는 동아리면 false */
    public boolean reset(String club) {
        return setScore(club, 0);
    }

    /** 모든 동아리 점수를 0점으로 */
    public void resetAll() {
        clubScores.clear();
        save();
    }

    /** 저장 파일을 지정하고 읽어 온다. 서버 시작 때 한 번 호출한다. */
    public void load(File dataFile) {
        synchronized (ioLock) {
            pendingSnapshot.set(null);
            this.file = dataFile;
            writtenSeq = seq.get();
        }
        clubScores.clear();
        if (dataFile == null || !dataFile.exists()) return;
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(dataFile);
        for (String key : yaml.getKeys(false)) {
            clubScores.put(key.toUpperCase(Locale.ROOT), yaml.getInt(key));
        }
    }

    private void save() {
        File target = this.file;
        if (target == null) return; // 저장 위치가 정해지지 않았으면(테스트) 메모리에만 둔다
        Snapshot snap = new Snapshot(seq.incrementAndGet(), target, Map.copyOf(clubScores));
        if (!asyncSaves) {
            synchronized (ioLock) {
                if (snap.seq() > writtenSeq) {
                    writeSnapshot(snap);
                    writtenSeq = snap.seq();
                    pendingSnapshot.updateAndGet(cur -> cur != null && cur.seq() <= snap.seq() ? null : cur);
                }
            }
            return;
        }
        pendingSnapshot.set(snap);
        scheduleDrain();
    }

    private void scheduleDrain() {
        ExecutorService exec = saveExecutor;
        if (exec == null || !saveScheduled.compareAndSet(false, true)) return;
        try {
            exec.execute(() -> {
                try {
                    while (true) {
                        Snapshot next = pendingSnapshot.getAndSet(null);
                        if (next == null) break;
                        synchronized (ioLock) {
                            if (next.seq() > writtenSeq && next.target() != null) {
                                writeSnapshot(next);
                                writtenSeq = next.seq();
                            }
                        }
                    }
                } finally {
                    saveScheduled.set(false);
                    if (pendingSnapshot.get() != null && saveExecutor != null) {
                        scheduleDrain();
                    }
                }
            });
        } catch (RuntimeException e) {
            saveScheduled.set(false);
            Logger log = asyncLogger != null ? asyncLogger : Logger.getLogger("ishsMinecraftRpg");
            log.warning("club-scores.yml 비동기 저장을 예약하지 못했습니다: " + e.getMessage());
        }
    }

    private void writeSnapshot(Snapshot snap) {
        YamlConfiguration yaml = new YamlConfiguration();
        snap.scores().forEach(yaml::set);
        Path target = snap.target().toPath();
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Path parent = target.getParent();
            if (parent != null) Files.createDirectories(parent);
            yaml.save(temp.toFile());
            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            Logger log = asyncLogger != null ? asyncLogger : Logger.getLogger("ishsMinecraftRpg");
            log.warning("club-scores.yml 을 저장하지 못했습니다: " + e.getMessage());
        }
    }
}
