package kr.ishs.raibit.ishsMinecraftRpg.auth;

import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Marker;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.LoggerContext;
import org.apache.logging.log4j.core.filter.AbstractFilter;
import org.apache.logging.log4j.message.Message;
import org.apache.logging.log4j.message.ParameterizedMessage;

import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;

/**
 * Prevents accidental slash-prefixed passwords typed by unauthenticated players from being written
 * to the console or {@code logs/latest.log} via server command logging.
 */
public final class AuthCommandLogFilter extends AbstractFilter {
    private static final String MARKER = "issued server command:";

    private final Predicate<String> isUnauthenticatedName;
    private final AtomicBoolean active = new AtomicBoolean(true);

    AuthCommandLogFilter(Predicate<String> isUnauthenticatedName) {
        this.isUnauthenticatedName = isUnauthenticatedName;
    }

    /** Installs the filter on the Log4j2 root logger and returns a handle that removes it cleanly. */
    public static AutoCloseable install(Predicate<String> isUnauthenticatedName, java.util.logging.Logger pluginLogger) {
        try {
            org.apache.logging.log4j.Logger root = LogManager.getRootLogger();
            if (!(root instanceof Logger coreLogger)) {
                return () -> {};
            }
            AuthCommandLogFilter filter = new AuthCommandLogFilter(isUnauthenticatedName);
            filter.start();
            coreLogger.addFilter(filter);
            return () -> {
                if (!filter.active.compareAndSet(true, false)) return;
                try {
                    filter.stop();
                    coreLogger.get().removeFilter(filter);
                    if (LogManager.getContext(false) instanceof LoggerContext ctx) {
                        ctx.updateLoggers();
                    }
                } catch (LinkageError | RuntimeException ignored) {}
            };
        } catch (LinkageError | RuntimeException e) {
            if (pluginLogger != null) {
                pluginLogger.warning("[Auth] 명령어 로그 필터를 등록하지 못했습니다: " + e.getMessage());
            }
            return () -> {};
        }
    }

    static boolean shouldBlockLogMessage(String formatted, Predicate<String> isUnauthenticatedName) {
        if (formatted == null || formatted.isEmpty() || isUnauthenticatedName == null) return false;
        String lower = formatted.toLowerCase(Locale.ROOT);
        int idx = lower.indexOf(MARKER);
        if (idx <= 0) return false;

        String before = formatted.substring(0, idx).trim();
        if (before.isEmpty()) return false;
        int space = lastWhitespaceIndex(before);
        String playerName = space >= 0 ? before.substring(space + 1) : before;
        if (playerName.isEmpty() || !isUnauthenticatedName.test(playerName)) return false;

        String command = formatted.substring(idx + MARKER.length()).trim();
        return !isAllowedUnauthenticatedCommand(command);
    }

    static boolean isAllowedUnauthenticatedCommand(String command) {
        if (command == null) return false;
        String trimmed = command.trim();
        return trimmed.equalsIgnoreCase("/인증") || trimmed.equalsIgnoreCase("/ishsminecraftrpg:인증");
    }

    private static int lastWhitespaceIndex(String s) {
        for (int i = s.length() - 1; i >= 0; i--) {
            if (Character.isWhitespace(s.charAt(i))) return i;
        }
        return -1;
    }

    private Result decide(String formatted) {
        if (!active.get()) return Result.NEUTRAL;
        return shouldBlockLogMessage(formatted, isUnauthenticatedName) ? Result.DENY : Result.NEUTRAL;
    }

    @Override
    public Result filter(LogEvent event) {
        if (event == null || event.getMessage() == null) return Result.NEUTRAL;
        return decide(event.getMessage().getFormattedMessage());
    }

    @Override
    public Result filter(Logger logger, Level level, Marker marker, String msg, Object... params) {
        if (msg == null) return Result.NEUTRAL;
        String formatted = (params == null || params.length == 0)
                ? msg
                : new ParameterizedMessage(msg, params).getFormattedMessage();
        return decide(formatted);
    }

    @Override
    public Result filter(Logger logger, Level level, Marker marker, Object msg, Throwable t) {
        return msg == null ? Result.NEUTRAL : decide(String.valueOf(msg));
    }

    @Override
    public Result filter(Logger logger, Level level, Marker marker, Message msg, Throwable t) {
        return msg == null ? Result.NEUTRAL : decide(msg.getFormattedMessage());
    }
}
