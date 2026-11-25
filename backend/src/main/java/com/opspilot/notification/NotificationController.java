package com.opspilot.notification;

import java.time.Clock;
import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.notification.dto.NotificationViews;

/**
 * Notifications of the caller (any organization user: staff, technician or customer). Recipient = the token's user;
 * another user's notification id is 404. Contract: API_DOCUMENTATION.md section 14.
 */
@RestController
@RequestMapping("/api/v1/notifications")
@PreAuthorize("hasAnyRole('ADMIN', 'MANAGER', 'TECHNICIAN', 'CUSTOMER')")
public class NotificationController {

    private final NotificationRepository notifications;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    NotificationController(NotificationRepository notifications, CurrentUserProvider currentUserProvider, Clock clock) {
        this.notifications = notifications;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public PageResponse<NotificationViews.Item> mine(@RequestParam(defaultValue = "false") boolean unreadOnly,
                                                     @PageableDefault(size = 20) Pageable requested) {
        CurrentUser me = currentUserProvider.require();
        Pageable pageable = org.springframework.data.domain.PageRequest.of(requested.getPageNumber(),
                Math.min(requested.getPageSize(), Pageables.MAX_PAGE_SIZE));
        return PageResponse.of(notifications.mine(me.requireTenantId(), me.userId(), unreadOnly, pageable),
                NotificationController::view);
    }

    @GetMapping("/unread-count")
    @Transactional(readOnly = true)
    public NotificationViews.UnreadCount unreadCount() {
        CurrentUser me = currentUserProvider.require();
        return new NotificationViews.UnreadCount(
                notifications.countByTenantIdAndRecipientIdAndReadAtIsNull(me.requireTenantId(), me.userId()));
    }

    @PostMapping("/{id}/read")
    @Transactional
    public NotificationViews.Item read(@PathVariable UUID id) {
        CurrentUser me = currentUserProvider.require();
        Notification n = notifications.findByIdAndTenantIdAndRecipientId(id, me.requireTenantId(), me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Notification", id));
        n.markRead(clock.instant());
        return view(n);
    }

    @PostMapping("/read-all")
    @Transactional
    public ResponseEntity<Void> readAll() {
        CurrentUser me = currentUserProvider.require();
        notifications.markAllRead(me.requireTenantId(), me.userId(), clock.instant());
        return ResponseEntity.noContent().build();
    }

    private static NotificationViews.Item view(Notification n) {
        return new NotificationViews.Item(n.getId(), n.getType(), n.getTitle(), n.getBody(), n.getLink(),
                n.getCreatedAt(), n.getReadAt());
    }
}
