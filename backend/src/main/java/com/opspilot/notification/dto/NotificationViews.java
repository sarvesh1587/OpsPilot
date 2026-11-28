package com.opspilot.notification.dto;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.notification.EmailStatus;
import com.opspilot.notification.NotificationType;

public final class NotificationViews {

    private NotificationViews() {
    }

    public record Item(UUID id, NotificationType type, String title, String body, String link, Instant createdAt,
                       Instant readAt) {
    }

    public record UnreadCount(long unread) {
    }

    /** Admin view of the outbox: no email body (it may contain personal details). */
    public record OutboxEntry(UUID id, UUID recipientId, String toAddress, String subject, EmailStatus status,
                              int attempts, Instant nextAttemptAt, String lastError, String sentVia, Instant sentAt,
                              Instant createdAt) {
    }

    /** mode: "SMTP" (really sent) or "LOG" (only logged). */
    public record MailSettings(String mode) {
    }

    /** to: optional; empty = the signed-in admin's own address. */
    public record TestEmailRequest(@jakarta.validation.constraints.Email @jakarta.validation.constraints.Size(max = 254) String to) {
    }

    public record TestEmailResult(String mode, String sentTo) {
    }
}
