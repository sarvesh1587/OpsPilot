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
}
