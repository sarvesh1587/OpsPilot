package com.opspilot.auth;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes refresh tokens nobody can use any more (D-056).
 *
 * <p>Deleted per <b>family</b>, and only when every token of the family expired more than a day ago. Deleting a
 * single old rotated token while its family is still alive would break reuse detection (D-016): a stolen old token
 * would then look "unknown" instead of "reused", and the family would not be revoked.
 */
@Component
class RefreshTokenCleanup {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenCleanup.class);
    static final Duration GRACE = Duration.ofDays(1);

    private final JdbcTemplate jdbc;
    private final Clock clock;

    RefreshTokenCleanup(JdbcTemplate jdbc, Clock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    /** Every night at 03:30 server time; several app instances running it at once is harmless (plain DELETE). */
    @Scheduled(cron = "${opspilot.auth.refresh-token-cleanup-cron:0 30 3 * * *}")
    @Transactional
    public int cleanup() {
        int deleted = jdbc.update("""
                DELETE FROM refresh_tokens
                 WHERE family_id IN (SELECT family_id FROM refresh_tokens
                                      GROUP BY family_id
                                     HAVING max(expires_at) < ?)""",
                Timestamp.from(clock.instant().minus(GRACE)));
        if (deleted > 0) {
            log.info("Deleted {} expired refresh tokens", deleted);
        }
        return deleted;
    }
}
