package com.opspilot.notification;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.notification.dto.NotificationViews;

/** ADMIN: what emails went out for my organization, and which failed (status=FAILED is the dead-letter list). */
@RestController
@RequestMapping("/api/v1/email-outbox")
@PreAuthorize("hasRole('ADMIN')")
public class EmailOutboxController {

    private final OutboxEmailRepository outbox;
    private final CurrentUserProvider currentUserProvider;
    private final java.time.Clock clock;
    private final EmailSender sender;
    private final com.opspilot.user.ContactDirectory contacts;

    EmailOutboxController(OutboxEmailRepository outbox, CurrentUserProvider currentUserProvider, java.time.Clock clock,
                          EmailSender sender, com.opspilot.user.ContactDirectory contacts) {
        this.outbox = outbox;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.sender = sender;
        this.contacts = contacts;
    }

    /** Is email really being sent? "SMTP" = yes, "LOG" = only written to the server log (D-083). */
    @GetMapping("/settings")
    public NotificationViews.MailSettings settings() {
        return new NotificationViews.MailSettings(sender.channel());
    }

    /**
     * Sends one test email right now (not through the outbox), so a wrong password or blocked port shows up as a
     * readable message on screen instead of a FAILED row later. Goes to the signed-in admin's own address, or to the
     * address typed in (demo accounts often have made-up addresses).
     */
    @org.springframework.web.bind.annotation.PostMapping("/test")
    @Transactional(readOnly = true)
    public NotificationViews.TestEmailResult sendTest(
            @org.springframework.web.bind.annotation.RequestBody(required = false)
            @jakarta.validation.Valid NotificationViews.TestEmailRequest request) {
        var me = currentUserProvider.require();
        var contact = contacts.active(me.requireTenantId(), java.util.Set.of(me.userId())).stream().findFirst()
                .orElseThrow(() -> new com.opspilot.common.exception.BusinessRuleViolationException(
                        "Your account has no active email address"));
        String to = request == null || request.to() == null || request.to().isBlank()
                ? contact.email() : request.to().trim();
        try {
            sender.send(to, "OpsPilot test email",
                    "Hello " + contact.fullName() + ",\n\nThis is a test email from OpsPilot. If you can read this, "
                            + "email sending works: invitations, password resets and notifications will now reach "
                            + "people's inboxes.\n\n- OpsPilot");
        } catch (org.springframework.mail.MailAuthenticationException ex) {
            throw new com.opspilot.common.exception.BusinessRuleViolationException("The email server did not accept "
                    + "the username or password. For Gmail, use a 16-letter App Password, not your normal password.");
        } catch (org.springframework.mail.MailException ex) {
            String reason = String.valueOf(ex.getMostSpecificCause().getMessage());
            throw new com.opspilot.common.exception.BusinessRuleViolationException("The test email could not be sent: "
                    + (reason.length() > 300 ? reason.substring(0, 300) : reason));
        } catch (IllegalStateException ex) {
            // Gmail API mode: Google's short reason (never contains a token), e.g. a revoked refresh token
            String reason = String.valueOf(ex.getMessage());
            throw new com.opspilot.common.exception.BusinessRuleViolationException("The test email could not be sent: "
                    + (reason.length() > 300 ? reason.substring(0, 300) : reason));
        }
        return new NotificationViews.TestEmailResult(sender.channel(), to);
    }

    /** Puts a FAILED email back in the queue with a fresh set of attempts (422 for any other status). */
    @org.springframework.web.bind.annotation.PostMapping("/{id}/retry")
    @Transactional
    public NotificationViews.OutboxEntry retry(@org.springframework.web.bind.annotation.PathVariable java.util.UUID id) {
        OutboxEmail e = outbox.findByIdAndTenantId(id, currentUserProvider.require().requireTenantId())
                .orElseThrow(() -> new com.opspilot.common.exception.ResourceNotFoundException("Email", id));
        e.requeue(clock.instant());
        return view(e);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<NotificationViews.OutboxEntry> list(@RequestParam(required = false) EmailStatus status,
                                                            @PageableDefault(size = 50) Pageable requested) {
        Pageable pageable = PageRequest.of(requested.getPageNumber(),
                Math.min(requested.getPageSize(), Pageables.MAX_PAGE_SIZE));
        return PageResponse.of(outbox.forTenant(currentUserProvider.require().requireTenantId(), status, pageable),
                EmailOutboxController::view);
    }

    private static NotificationViews.OutboxEntry view(OutboxEmail e) {
        return new NotificationViews.OutboxEntry(e.getId(), e.getRecipientId(), e.getToAddress(), e.getSubject(),
                e.getStatus(), e.getAttempts(), e.getNextAttemptAt(), e.getLastError(), e.getSentVia(), e.getSentAt(),
                e.getCreatedAt());
    }
}
