package com.opspilot.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UuidGenerator;

/** One email waiting to be (or already) delivered. Written in the business transaction, sent later by EmailDispatcher. */
@Getter
@Entity
@Table(name = "email_outbox")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class OutboxEmail {

    static final int MAX_ATTEMPTS = 5;

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "recipient_id", nullable = false, updatable = false)
    private UUID recipientId;

    @Column(name = "to_address", nullable = false, length = 254, updatable = false)
    private String toAddress;

    @Column(nullable = false, length = 200, updatable = false)
    private String subject;

    @Column(nullable = false, updatable = false, columnDefinition = "text")
    private String body;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EmailStatus status;

    @Column(nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 500)
    private String lastError;

    @Column(name = "sent_via", length = 10)
    private String sentVia;

    @Column(name = "sent_at")
    private Instant sentAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** PLAIN = body is final. INVITATION / PASSWORD_RESET = body has {@link #SETUP_LINK} filled in at send time (D-057, D-072). */
    @Column(nullable = false, length = 20, updatable = false)
    private String kind = "PLAIN";

    static final String SETUP_LINK = "{{SETUP_LINK}}";

    static OutboxEmail invitation(UUID tenantId, UUID recipientId, String toAddress, String subject, String bodyTemplate,
                                  Instant now) {
        if (!bodyTemplate.contains(SETUP_LINK)) {
            throw new IllegalArgumentException("invitation body needs the " + SETUP_LINK + " placeholder");
        }
        OutboxEmail email = new OutboxEmail(tenantId, recipientId, toAddress, subject, bodyTemplate, now);
        email.kind = "INVITATION";
        return email;
    }

    boolean isInvitation() {
        return "INVITATION".equals(kind);
    }

    /** Like an invitation: the worker fills {@link #SETUP_LINK} with a fresh reset link at send time (D-072). */
    static OutboxEmail passwordReset(UUID tenantId, UUID recipientId, String toAddress, String subject,
                                     String bodyTemplate, Instant now) {
        OutboxEmail email = invitation(tenantId, recipientId, toAddress, subject, bodyTemplate, now);
        email.kind = "PASSWORD_RESET";
        return email;
    }

    boolean isPasswordReset() {
        return "PASSWORD_RESET".equals(kind);
    }

    void cancel(String reason, Instant at) {
        this.status = EmailStatus.CANCELLED;
        this.lastError = reason;
        this.nextAttemptAt = at;
    }

    OutboxEmail(UUID tenantId, UUID recipientId, String toAddress, String subject, String body, Instant now) {
        this.tenantId = tenantId;
        this.recipientId = recipientId;
        this.toAddress = toAddress;
        this.subject = subject;
        this.body = body;
        this.status = EmailStatus.PENDING;
        this.nextAttemptAt = now;
        this.createdAt = now;
    }

    void markSent(String via, Instant at) {
        this.status = EmailStatus.SENT;
        this.attempts++;
        this.sentVia = via;
        this.sentAt = at;
        this.lastError = null;
    }

    /** Admin "send it again" for a dead-lettered email (e.g. after fixing the SMTP settings). */
    void requeue(Instant now) {
        if (status != EmailStatus.FAILED) {
            throw new com.opspilot.common.exception.BusinessRuleViolationException(
                    "Only FAILED emails can be retried; this one is " + status);
        }
        this.status = EmailStatus.PENDING;
        this.attempts = 0;
        this.nextAttemptAt = now;
    }

    /** Exponential backoff: 1, 2, 4, 8 minutes; after MAX_ATTEMPTS the email is FAILED (visible to admins). */
    void markFailed(String error, Instant at) {
        this.attempts++;
        this.lastError = error == null ? null : error.substring(0, Math.min(500, error.length()));
        if (attempts >= MAX_ATTEMPTS) {
            this.status = EmailStatus.FAILED;
        } else {
            this.nextAttemptAt = at.plus(Duration.ofMinutes(1L << (attempts - 1)));
        }
    }
}
