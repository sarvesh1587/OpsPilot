package com.opspilot.notification;

import java.time.Clock;
import java.util.Map;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.user.PasswordResetRequestedEvent;

/** Queues the reset email in the request's transaction (outbox, D-040). The link is created at send time (D-072). */
@Component
class PasswordResetEmailListener {

    static final java.time.Duration RESEND_GAP = java.time.Duration.ofMinutes(2);

    private final OutboxEmailRepository outbox;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    PasswordResetEmailListener(OutboxEmailRepository outbox, JdbcTemplate jdbc, Clock clock) {
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void on(PasswordResetRequestedEvent e) {
        // someone pressing "send" again and again (or a script) must not flood the person's inbox: one per 2 minutes
        Boolean recent = jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM email_outbox WHERE kind = 'PASSWORD_RESET' AND recipient_id = ?"
                        + " AND created_at > ?)", Boolean.class, e.userId(),
                java.sql.Timestamp.from(clock.instant().minus(RESEND_GAP)));
        if (Boolean.TRUE.equals(recent)) {
            return;
        }
        Map<String, Object> org = jdbc.queryForMap("SELECT code, name FROM tenants WHERE id = ?", e.tenantId());
        String body = """
                Hello %s,

                Someone (hopefully you) asked to reset your OpsPilot password for %s.

                Choose a new password here (the link works once, for one hour):
                %s

                Organization code for signing in: %s

                If you did not ask for this, ignore this email: your password stays the same.""".formatted(
                e.fullName(), org.get("name"), OutboxEmail.SETUP_LINK, org.get("code"));
        outbox.save(OutboxEmail.passwordReset(e.tenantId(), e.userId(), e.email(),
                "OpsPilot: reset your password", body, clock.instant()));
    }
}
