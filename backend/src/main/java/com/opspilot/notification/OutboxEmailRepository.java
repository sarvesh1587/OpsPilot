package com.opspilot.notification;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.NativeQuery;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

interface OutboxEmailRepository extends Repository<OutboxEmail, UUID> {

    OutboxEmail save(OutboxEmail email);

    java.util.Optional<OutboxEmail> findByIdAndTenantId(UUID id, UUID tenantId);

    /**
     * The worker's claim query. FOR UPDATE locks the rows for this transaction; SKIP LOCKED makes a second worker
     * (another app instance) take different rows instead of waiting, so one email is never sent twice in parallel.
     * The only cross-tenant query in the application: it is infrastructure, not a user request (D-041).
     */
    @NativeQuery("""
            SELECT * FROM email_outbox
            WHERE status = 'PENDING' AND next_attempt_at <= :now
            ORDER BY next_attempt_at
            LIMIT :limit
            FOR UPDATE SKIP LOCKED
            """)
    List<OutboxEmail> claimDue(@Param("now") Instant now, @Param("limit") int limit);

    @Query("""
            select e from OutboxEmail e
            where e.tenantId = :tenantId and (:status is null or e.status = :status)
            order by e.createdAt desc
            """)
    Page<OutboxEmail> forTenant(@Param("tenantId") UUID tenantId, @Param("status") EmailStatus status,
                                Pageable pageable);
}
