package kr.ishs.raibit.ishsMinecraftRpg.auth;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;

/**
 * Tracks failed authentication attempts per player UUID and IP address with a sliding window and
 * temporary lockout so reconnecting never resets brute-force limits.
 */
final class AuthRateLimiter {
    static final long WINDOW_MS = 10 * 60_000L;
    static final long LOCKOUT_MS = 5 * 60_000L;
    static final int MAX_ENTRIES = 4096;

    private record Entry(int count, long windowStartMs, long lockedUntilMs) {
        boolean isExpired(long nowMs) {
            return lockedUntilMs <= nowMs && nowMs - windowStartMs >= WINDOW_MS;
        }
    }

    private final LongSupplier clockMs;
    private final Map<UUID, Entry> byUuid = new ConcurrentHashMap<>();
    private final Map<String, Entry> byIp = new ConcurrentHashMap<>();

    AuthRateLimiter() {
        this(System::currentTimeMillis);
    }

    AuthRateLimiter(LongSupplier clockMs) {
        this.clockMs = clockMs;
    }

    /** Returns the remaining lockout duration in milliseconds for the UUID or IP, or 0 if not locked. */
    long lockedRemainingMs(UUID uuid, String ip) {
        long now = clockMs.getAsLong();
        long uuidLeft = remaining(byUuid, uuid, now);
        String key = normalizeIp(ip);
        long ipLeft = key == null ? 0L : remaining(byIp, key, now);
        return Math.max(uuidLeft, ipLeft);
    }

    static int ipThreshold(int maxFail) {
        int uuidLimit = Math.max(1, maxFail);
        return Math.max(uuidLimit * 10, 50);
    }

    /** Records one failed credential attempt and returns the active UUID failure count. */
    int recordFailure(UUID uuid, String ip, int maxFail) {
        int uuidLimit = Math.max(1, maxFail);
        int ipLimit = ipThreshold(maxFail);
        long now = clockMs.getAsLong();
        evictIfNeeded(byUuid, now);
        int uuidCount = increment(byUuid, uuid, uuidLimit, now);
        String key = normalizeIp(ip);
        if (key != null) {
            evictIfNeeded(byIp, now);
            increment(byIp, key, ipLimit, now);
        }
        return uuidCount;
    }

    /** Returns the active (non-expired) failure count for the UUID. */
    int getUuidFailures(UUID uuid) {
        long now = clockMs.getAsLong();
        Entry entry = byUuid.get(uuid);
        if (entry == null) return 0;
        if (entry.isExpired(now)) {
            byUuid.remove(uuid, entry);
            return 0;
        }
        return entry.count();
    }

    /** Clears UUID failure tracking after a successful login. IP tracking is kept until expiry. */
    void recordSuccess(UUID uuid) {
        if (uuid != null) byUuid.remove(uuid);
    }

    private static <K> long remaining(Map<K, Entry> map, K key, long now) {
        if (key == null) return 0L;
        Entry entry = map.get(key);
        if (entry == null) return 0L;
        if (entry.lockedUntilMs() > now) return entry.lockedUntilMs() - now;
        if (entry.isExpired(now)) map.remove(key, entry);
        return 0L;
    }

    private static <K> int increment(Map<K, Entry> map, K key, int threshold, long now) {
        Entry updated = map.compute(key, (k, existing) -> {
            if (existing == null || now - existing.windowStartMs() >= WINDOW_MS) {
                long lockedUntil = 1 >= threshold ? now + LOCKOUT_MS : 0L;
                return new Entry(1, now, lockedUntil);
            }
            int nextCount = existing.count() + 1;
            long lockedUntil = existing.lockedUntilMs();
            if (nextCount >= threshold && lockedUntil <= now) {
                lockedUntil = now + LOCKOUT_MS;
            }
            return new Entry(nextCount, existing.windowStartMs(), lockedUntil);
        });
        return updated.count();
    }

    private static <K> void evictIfNeeded(Map<K, Entry> map, long now) {
        if (map.size() <= MAX_ENTRIES) return;
        map.entrySet().removeIf(e -> e.getValue().isExpired(now));
        if (map.size() > MAX_ENTRIES) {
            int excess = map.size() - MAX_ENTRIES;
            var it = map.entrySet().iterator();
            while (excess > 0 && it.hasNext()) {
                it.next();
                it.remove();
                excess--;
            }
        }
    }

    private static String normalizeIp(String ip) {
        if (ip == null) return null;
        String trimmed = ip.trim().toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }
}
