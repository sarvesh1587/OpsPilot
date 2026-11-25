package com.opspilot.user;

import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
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
}
