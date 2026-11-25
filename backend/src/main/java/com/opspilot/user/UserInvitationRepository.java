package com.opspilot.user;

import java.util.Optional;
import java.util.UUID;

import java.time.Instant;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.repository.Repository;

/**
 * Extends the bare Spring Data "Repository" marker instead of JpaRepository: it exposes ONLY the methods we
 * declare. There is no findById(id) or findAll() that could read another tenant's invitations by mistake.
 * This is the "compile-safe repository" pattern proposed for tenant-owned data (see DECISIONS.md).
 */
interface UserInvitationRepository extends Repository<UserInvitation, UUID> {

    UserInvitation save(UserInvitation invitation);

    /**
     * Lookup by the hash of the link token (public accept endpoint; the token itself proves which tenant).
     * FOR UPDATE so two simultaneous "accept" clicks can't both succeed.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<UserInvitation> findByTokenHash(String tokenHash);

    /** Re-invite: old links stop working. Scoped by tenant AND user, like every tenant-owned query. */
    @Modifying
    @Query("""
            update UserInvitation i set i.revokedAt = :now
            where i.tenantId = :tenantId and i.userId = :userId
              and i.acceptedAt is null and i.revokedAt is null
            """)
    int revokeOpenInvitations(@Param("tenantId") UUID tenantId, @Param("userId") UUID userId,
                              @Param("now") Instant now);
}
