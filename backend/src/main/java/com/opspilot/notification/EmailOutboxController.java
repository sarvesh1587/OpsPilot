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

    EmailOutboxController(OutboxEmailRepository outbox, CurrentUserProvider currentUserProvider, java.time.Clock clock) {
        this.outbox = outbox;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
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
