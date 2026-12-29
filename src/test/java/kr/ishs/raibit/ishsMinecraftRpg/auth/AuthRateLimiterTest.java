package kr.ishs.raibit.ishsMinecraftRpg.auth;

import org.junit.jupiter.api.Test;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthRateLimiterTest {

    @Test
    void uuidLockoutPersistsAndExpiresWithClock() {
        AtomicLong now = new AtomicLong(1_000_000L);
        AuthRateLimiter limiter = new AuthRateLimiter(now::get);
        UUID player = UUID.randomUUID();

        assertEquals(0L, limiter.lockedRemainingMs(player, "203.0.113.10"));
        assertEquals(1, limiter.recordFailure(player, "203.0.113.10", 3));
        assertEquals(2, limiter.recordFailure(player, "203.0.113.10", 3));
        assertEquals(0L, limiter.lockedRemainingMs(player, "203.0.113.10"));

        // Simulating disconnect/reconnect without clearing limiter still triggers lockout on attempt 3
        assertEquals(3, limiter.recordFailure(player, "203.0.113.10", 3));
        assertTrue(limiter.lockedRemainingMs(player, "203.0.113.10") > 0L);

        // Advances past lockout + sliding window
        now.addAndGet(Math.max(AuthRateLimiter.WINDOW_MS, AuthRateLimiter.LOCKOUT_MS) + 1L);
        assertEquals(0L, limiter.lockedRemainingMs(player, "203.0.113.10"));
        assertEquals(0, limiter.getUuidFailures(player));
    }

    @Test
    void ipLockoutStopsRotatingUuidsAndSuccessClearsOnlyUuid() {
        AtomicLong now = new AtomicLong(5_000_000L);
        AuthRateLimiter limiter = new AuthRateLimiter(now::get);
        String ip = "198.51.100.7";

        int threshold = AuthRateLimiter.ipThreshold(5);
        assertEquals(50, threshold);
        for (int i = 0; i < threshold - 1; i++) {
            UUID alt = UUID.randomUUID();
            limiter.recordFailure(alt, ip, 5);
            limiter.recordSuccess(alt);
            assertEquals(0, limiter.getUuidFailures(alt));
            assertEquals(0L, limiter.lockedRemainingMs(UUID.randomUUID(), ip));
        }

        UUID last = UUID.randomUUID();
        limiter.recordFailure(last, ip, 5);
        assertTrue(limiter.lockedRemainingMs(UUID.randomUUID(), ip) > 0L);
    }

    @Test
    void successClearsUuidFailuresBeforeLockout() {
        AtomicLong now = new AtomicLong(10_000L);
        AuthRateLimiter limiter = new AuthRateLimiter(now::get);
        UUID player = UUID.randomUUID();

        limiter.recordFailure(player, "192.0.2.5", 3);
        limiter.recordFailure(player, "192.0.2.5", 3);
        assertEquals(2, limiter.getUuidFailures(player));

        limiter.recordSuccess(player);
        assertEquals(0, limiter.getUuidFailures(player));
        assertEquals(0L, limiter.lockedRemainingMs(player, "192.0.2.5"));
    }
}
