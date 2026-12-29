package kr.ishs.raibit.ishsMinecraftRpg.festival;

import java.util.HashMap;
import java.util.Map;

/**
 * Per-base timers that last only while the server runs: the cooldown between siege hits, the
 * cooldown between repairs, the window in which a base has no hit cooldown and cannot be
 * repaired, and when it was last attacked.
 */
final class SiegeGuard {
    private final Map<String, Long> hitReady = new HashMap<>();
    private final Map<String, Long> repairReady = new HashMap<>();
    private final Map<String, Long> lockedUntil = new HashMap<>();
    private final Map<String, Long> lastAttack = new HashMap<>();
    private final Map<String, Hit> lastHit = new HashMap<>();

    private record Hit(long at, int dealt) {}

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

    /** An attack on the base; {@code dealt} is 0 when it has done no damage (yet). */
    void attacked(String team, long now, int dealt) {
        lastAttack.put(team, now);
        if (dealt > 0) lastHit.put(team, new Hit(now, dealt));
    }

    boolean attackedWithin(String team, long now, long millis) {
        Long at = lastAttack.get(team);
        return at != null && now - at < millis;
    }

    /** Damage of the last hit if it landed within {@code millis}, otherwise 0. */
    int recentDamage(String team, long now, long millis) {
        Hit hit = lastHit.get(team);
        return hit != null && now - hit.at < millis ? hit.dealt : 0;
    }

    void clear() {
        hitReady.clear();
        repairReady.clear();
        lockedUntil.clear();
        lastAttack.clear();
        lastHit.clear();
    }
}
