package com.opspilot.notification;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Every query is scoped by tenant AND recipient: a user only ever sees their own notifications. */
interface NotificationRepository extends Repository<Notification, UUID> {

    Notification save(Notification notification);

    Optional<Notification> findByIdAndTenantIdAndRecipientId(UUID id, UUID tenantId, UUID recipientId);

    @Query("""
            select n from Notification n
            where n.tenantId = :tenantId and n.recipientId = :recipientId and (:unreadOnly = false or n.readAt is null)
            order by n.createdAt desc
            """)
    Page<Notification> mine(@Param("tenantId") UUID tenantId, @Param("recipientId") UUID recipientId,
                            @Param("unreadOnly") boolean unreadOnly, Pageable pageable);

    long countByTenantIdAndRecipientIdAndReadAtIsNull(UUID tenantId, UUID recipientId);

    @Modifying
    @Query("""
            update Notification n set n.readAt = :at
            where n.tenantId = :tenantId and n.recipientId = :recipientId and n.readAt is null
            """)
    int markAllRead(@Param("tenantId") UUID tenantId, @Param("recipientId") UUID recipientId, @Param("at") Instant at);
}
