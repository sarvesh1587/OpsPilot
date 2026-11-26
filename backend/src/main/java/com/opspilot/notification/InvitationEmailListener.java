package com.opspilot.notification;

import java.time.Clock;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.user.InvitationIssuedEvent;

/**
 * Queues the invitation email in the same transaction as the invitation (D-040 outbox, D-057).
 * The body holds a placeholder; the real link is created by the worker when the email is sent.
 */
@Component
class InvitationEmailListener {

    private static final DateTimeFormatter EXPIRY = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm");

    private final OutboxEmailRepository outbox;
    private final JdbcTemplate jdbc;
    private final Clock clock;

    InvitationEmailListener(OutboxEmailRepository outbox, JdbcTemplate jdbc, Clock clock) {
        this.outbox = outbox;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    void on(InvitationIssuedEvent e) {
        // Read-only lookup of the organization's code (needed to log in), name and time zone. A plain SQL read keeps
        // the notification module from depending on the tenant module's internals.
        Map<String, Object> org = jdbc.queryForMap("SELECT code, name, time_zone FROM tenants WHERE id = ?", e.tenantId());
        String expires = EXPIRY.withZone(ZoneId.of((String) org.get("time_zone"))).format(e.expiresAt());
        String body = """
                Hello %s,

                You have been invited to %s on OpsPilot.

                Set your password here (the link works once):
                %s

                The link expires on %s (%s). After that, ask your administrator for a new one.
                When you sign in, use the organization code: %s

                If you did not expect this email, you can ignore it.""".formatted(
                e.fullName(), org.get("name"), OutboxEmail.SETUP_LINK, expires, org.get("time_zone"), org.get("code"));
        outbox.save(OutboxEmail.invitation(e.tenantId(), e.userId(), e.email(),
                "OpsPilot: you're invited to " + org.get("name"), body, clock.instant()));
    }
}
