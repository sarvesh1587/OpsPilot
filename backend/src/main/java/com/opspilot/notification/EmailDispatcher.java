package com.opspilot.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Background worker: every few seconds, claims due PENDING emails and sends them. A failure only affects that one
 * email (retried with backoff); the business change that created it committed long ago.
 *
 * Trade-off: the email is sent while the row lock is held, so a slow SMTP server holds a DB connection for the batch.
 * Fine at this size (batch of 20); a bigger system would mark rows SENDING, commit, send, then update.
 */
@Component
public class EmailDispatcher {

    private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);
    static final int BATCH = 20;

    private final OutboxEmailRepository outbox;
    private final EmailSender sender;
    private final Clock clock;
    private final io.micrometer.core.instrument.MeterRegistry metrics;
    private final com.opspilot.user.UserInvitationService invitations;
    private final com.opspilot.user.PasswordResetService passwordResets;

    EmailDispatcher(OutboxEmailRepository outbox, EmailSender sender, Clock clock,
                    io.micrometer.core.instrument.MeterRegistry metrics,
                    com.opspilot.user.UserInvitationService invitations,
                    com.opspilot.user.PasswordResetService passwordResets) {
        this.invitations = invitations;
        this.passwordResets = passwordResets;
        this.outbox = outbox;
        this.sender = sender;
        this.clock = clock;
        this.metrics = metrics;
    }

    /** @return how many emails were attempted */
    @Transactional
    public int dispatchDue() {
        Instant now = clock.instant();
        List<OutboxEmail> due = outbox.claimDue(now, BATCH);
        for (OutboxEmail email : due) {
            String body = email.getBody();
            if (email.isInvitation() || email.isPasswordReset()) {
                // a fresh one-time link, only in memory: never written back to the outbox row (D-057, D-072)
                var link = email.isInvitation()
                        ? invitations.issueLinkForEmail(email.getTenantId(), email.getRecipientId())
                        : passwordResets.issueLinkForEmail(email.getTenantId(), email.getRecipientId());
                if (link.isEmpty()) {
                    email.cancel(email.isInvitation() ? "Not sent: the person is no longer waiting for an invitation"
                            : "Not sent: the account is no longer active", clock.instant());
                    metrics.counter("opspilot.emails", "result", "cancelled").increment();
                    continue;
                }
                body = body.replace(OutboxEmail.SETUP_LINK, link.get());
            }
            try {
                sender.send(email.getToAddress(), email.getSubject(), body);
                email.markSent(sender.channel(), clock.instant());
                metrics.counter("opspilot.emails", "result", "sent").increment();
            } catch (RuntimeException ex) {
                email.markFailed(ex.getClass().getSimpleName() + ": " + ex.getMessage(), clock.instant());
                // "dead" = gave up (FAILED): someone has to look. "retry" = will be tried again later.
                metrics.counter("opspilot.emails", "result",
                        email.getStatus() == EmailStatus.FAILED ? "dead" : "retry").increment();
                log.warn("Email {} attempt {} failed: {}", email.getId(), email.getAttempts(),
                        ex.getClass().getSimpleName());
            }
        }
        return due.size();
    }

    @Component
    @ConditionalOnProperty(name = "opspilot.mail.worker.enabled", havingValue = "true", matchIfMissing = true)
    static class Schedule {

        private final EmailDispatcher dispatcher;

        Schedule(EmailDispatcher dispatcher) {
            this.dispatcher = dispatcher;
        }

        @Scheduled(fixedDelayString = "${opspilot.mail.worker.interval:10s}")
        void run() {
            dispatcher.dispatchDue();
        }
    }
}
