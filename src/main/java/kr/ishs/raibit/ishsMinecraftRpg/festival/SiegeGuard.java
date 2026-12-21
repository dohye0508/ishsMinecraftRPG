package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-base timers that last only while the server runs: the cooldown between siege hits, the
 * cooldown between repairs, and the window in which a base has no hit cooldown and cannot be
 * repaired.
 */
final class SiegeGuard {
    private final Map<String, Long> hitReady = new HashMap<>();
    private final Map<String, Long> repairReady = new HashMap<>();
    private final Map<String, Long> lockedUntil = new HashMap<>();

    long hitWait(String team, long now) {
        if (locked(team, now)) return 0;
        return Math.max(0, hitReady.getOrDefault(team, 0L) - now);
    }

    void hit(String team, long now, long cooldownMillis) {
        hitReady.put(team, now + cooldownMillis);
    }

    boolean locked(String team, long now) {
        return lockedUntil.getOrDefault(team, 0L) > now;
    }

    long lockLeft(String team, long now) {
        return Math.max(0, lockedUntil.getOrDefault(team, 0L) - now);
    }

    void lock(String team, long now, long millis) {
        lockedUntil.merge(team, now + millis, Math::max);
    }

    long repairWait(String team, long now) {
        return Math.max(0, repairReady.getOrDefault(team, 0L) - now);
    }

    void repaired(String team, long now, long cooldownMillis) {
        repairReady.put(team, now + cooldownMillis);
    }

    void clear() {
        hitReady.clear();
        repairReady.clear();
        lockedUntil.clear();
    }
}
