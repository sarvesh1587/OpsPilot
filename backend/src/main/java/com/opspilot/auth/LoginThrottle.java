package com.opspilot.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.TooManyRequestsException;

/**
 * Brute-force protection (D-044): after maxFailures wrong logins for the same key within the window, that key is locked
 * for lockDuration and gets 429 without the password even being checked.
 *
 * - The key is what the caller TYPED (organization + email), never "does this user exist", so a locked unknown email
 *   looks exactly like a locked real one (no user enumeration).
 * - REQUIRES_NEW: a failed login throws and rolls back the login transaction; the failure count must still be saved.
 * - PostgreSQL, not Redis: one atomic upsert per failed login works across app instances; see D-044 for when Redis would
 *   be worth it.
 */
@Component
public class LoginThrottle {

    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final int maxFailures;
    private final Duration window;
    private final Duration lockDuration;

    LoginThrottle(JdbcTemplate jdbc, Clock clock,
                  @Value("${opspilot.auth.login-throttle.max-failures:5}") int maxFailures,
                  @Value("${opspilot.auth.login-throttle.window:15m}") Duration window,
                  @Value("${opspilot.auth.login-throttle.lock:15m}") Duration lockDuration) {
        this.jdbc = jdbc;
        this.clock = clock;
        this.maxFailures = maxFailures;
        this.window = window;
        this.lockDuration = lockDuration;
    }

    static String key(String scope, String email) {
        return scope.trim().toLowerCase(java.util.Locale.ROOT) + "|" + email.trim().toLowerCase(java.util.Locale.ROOT);
    }

    /** 429 if the key is locked right now. */
    @Transactional(propagation = Propagation.REQUIRES_NEW, readOnly = true)
    public void checkAllowed(String key) {
        Instant now = clock.instant();
        List<Timestamp> locked = jdbc.queryForList(
                "SELECT locked_until FROM login_throttle WHERE key_hash = ? AND locked_until > ?",
                Timestamp.class, hash(key), Timestamp.from(now));
        if (!locked.isEmpty()) {
            // round UP: telling a client "retry in 899 s" when 899.6 s remain would make it retry too early
            long seconds = Math.max(1, (Duration.between(now, locked.getFirst().toInstant()).toMillis() + 999) / 1000);
            throw new TooManyRequestsException(
                    "Too many failed login attempts. Try again in " + ((seconds + 59) / 60) + " minute(s).", seconds);
        }
    }

    /** Counts one failure (a new window starts when the old one expired); locks the key at maxFailures. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordFailure(String key) {
        Instant now = clock.instant();
        Timestamp nowTs = Timestamp.from(now);
        Timestamp windowStart = Timestamp.from(now.minus(window));
        Integer failures = jdbc.queryForObject("""
                INSERT INTO login_throttle (key_hash, failures, window_started_at, updated_at) VALUES (?, 1, ?, ?)
                ON CONFLICT (key_hash) DO UPDATE SET
                  failures = CASE WHEN login_throttle.window_started_at < ? THEN 1 ELSE login_throttle.failures + 1 END,
                  window_started_at = CASE WHEN login_throttle.window_started_at < ? THEN EXCLUDED.window_started_at
                                           ELSE login_throttle.window_started_at END,
                  updated_at = EXCLUDED.updated_at
                RETURNING failures
                """, Integer.class, hash(key), nowTs, nowTs, windowStart, windowStart);
        if (failures != null && failures >= maxFailures) {
            jdbc.update("UPDATE login_throttle SET locked_until = ?, failures = 0, window_started_at = ? WHERE key_hash = ?",
                    Timestamp.from(now.plus(lockDuration)), nowTs, hash(key));
        }
    }

    /** A correct password clears the history of that key. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordSuccess(String key) {
        jdbc.update("DELETE FROM login_throttle WHERE key_hash = ?", hash(key));
    }

    /** Rows untouched for a day carry no information any more. */
    @Scheduled(fixedDelayString = "${opspilot.auth.login-throttle.cleanup-interval:1h}")
    @Transactional
    public void cleanup() {
        jdbc.update("DELETE FROM login_throttle WHERE updated_at < ? AND (locked_until IS NULL OR locked_until < ?)",
                Timestamp.from(clock.instant().minus(Duration.ofDays(1))), Timestamp.from(clock.instant()));
    }

    private static String hash(String key) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }
}
