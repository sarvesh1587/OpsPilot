package com.opspilot.notification;

import java.time.Clock;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.user.ContactDirectory;
import com.opspilot.user.ContactDirectory.Contact;

/**
 * Writes notifications and outbox emails. MANDATORY: always inside the business transaction that caused them, so
 * either both the change and its notifications are saved, or neither (transactional outbox, D-040).
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
class NotificationService {

    private final NotificationRepository notifications;
    private final OutboxEmailRepository outbox;
    private final ContactDirectory contacts;
    private final Clock clock;
    private final String appUrl;

    NotificationService(NotificationRepository notifications, OutboxEmailRepository outbox, ContactDirectory contacts,
                        Clock clock, @Value("${opspilot.app-url}") String appUrl) {
        this.notifications = notifications;
        this.outbox = outbox;
        this.contacts = contacts;
        this.clock = clock;
        this.appUrl = appUrl.endsWith("/") ? appUrl.substring(0, appUrl.length() - 1) : appUrl;
    }

    record Message(NotificationType type, String title, String body, String link) {
    }

    void toUsers(UUID tenantId, Collection<UUID> userIds, Message m) {
        deliver(tenantId, contacts.active(tenantId, userIds), m);
    }

    void toOffice(UUID tenantId, Message m) {
        deliver(tenantId, contacts.activeOffice(tenantId), m);
    }

    private void deliver(UUID tenantId, List<Contact> recipients, Message m) {
        Instant now = clock.instant();
        for (Contact c : recipients) {
            notifications.save(new Notification(tenantId, c.id(), m.type(), m.title(), m.body(), m.link(), now));
            outbox.save(new OutboxEmail(tenantId, c.id(), c.email(), "OpsPilot: " + m.title(), emailBody(c, m), now));
        }
    }

    private String emailBody(Contact c, Message m) {
        return "Hello " + c.fullName() + ",\n\n" + m.body() + "\n\n"
                + (m.link() == null ? "" : "Open: " + appUrl + m.link() + "\n\n")
                + "This is an automatic message from OpsPilot.";
    }
}
