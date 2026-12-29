package kr.ishs.raibit.ishsMinecraftRpg.auth;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.Filter;
import org.apache.logging.log4j.core.impl.Log4jLogEvent;
import org.apache.logging.log4j.message.SimpleMessage;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AuthCommandLogFilterTest {

    @Test
    void blocksSlashCommandsForUnauthenticatedPlayersExceptExactAuthCommand() {
        Set<String> unauth = Set.of("guestplayer");
        AuthCommandLogFilter filter = new AuthCommandLogFilter(name -> unauth.contains(name.toLowerCase()));

        assertTrue(AuthCommandLogFilter.shouldBlockLogMessage(
                "GuestPlayer issued server command: /mySecretPassword123", name -> unauth.contains(name.toLowerCase())));
        assertTrue(AuthCommandLogFilter.shouldBlockLogMessage(
                "GuestPlayer issued server command: /인증 mySecretPassword123", name -> unauth.contains(name.toLowerCase())));
        assertFalse(AuthCommandLogFilter.shouldBlockLogMessage(
                "GuestPlayer issued server command: /인증", name -> unauth.contains(name.toLowerCase())));
        assertFalse(AuthCommandLogFilter.shouldBlockLogMessage(
                "GuestPlayer issued server command: /ishsminecraftrpg:인증", name -> unauth.contains(name.toLowerCase())));
        assertFalse(AuthCommandLogFilter.shouldBlockLogMessage(
                "VerifiedUser issued server command: /stat", name -> unauth.contains(name.toLowerCase())));
        assertFalse(AuthCommandLogFilter.shouldBlockLogMessage(
                "GuestPlayer joined the game", name -> unauth.contains(name.toLowerCase())));

        var denyEvent = Log4jLogEvent.newBuilder()
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("GuestPlayer issued server command: /p@ssword"))
                .build();
        assertEquals(Filter.Result.DENY, filter.filter(denyEvent));
        assertEquals(Filter.Result.DENY,
                filter.filter(null, Level.INFO, null, "{} issued server command: /{}", "GuestPlayer", "p@ssword"));

        var allowEvent = Log4jLogEvent.newBuilder()
                .setLevel(Level.INFO)
                .setMessage(new SimpleMessage("VerifiedUser issued server command: /lobby"))
                .build();
        assertEquals(Filter.Result.NEUTRAL, filter.filter(allowEvent));
    }
}
