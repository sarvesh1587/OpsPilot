package com.opspilot.user;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Tenant-scoped access to users, for features that act INSIDE one organization (employee management).
 *
 * Compile-safe by design (D-023): it extends the bare Spring Data Repository, so there is no findById(id) or
 * findAll() here. Every method requires a tenantId, which callers take from the JWT via CurrentUserProvider.
 * (UserRepository, with unscoped methods, remains for login and platform flows only.)
 */
interface TenantUserRepository extends Repository<User, UUID> {

    User save(User user);

    /** Flush now so the returned entity carries the bumped @Version (clients send it back on the next edit). */
    User saveAndFlush(User user);

    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);

    List<User> findByTenantIdAndStatusAndIdIn(UUID tenantId, UserStatus status, Collection<UUID> ids);

    List<User> findByTenantIdAndStatusAndRoleIn(UUID tenantId, UserStatus status, Collection<UserRole> roles);

    /** Several users of one role at once (e.g. all logins of one customer). */
    List<User> findByTenantIdAndRoleAndIdIn(UUID tenantId, UserRole role, Collection<UUID> ids);

    List<User> findByTenantIdAndRoleAndStatusOrderByFullNameAsc(UUID tenantId, UserRole role, UserStatus status);

    List<User> findByTenantIdAndRoleInAndIdIn(UUID tenantId, Collection<UserRole> roles, Collection<UUID> ids);

    /**
     * Employee list with optional filters. "(:role is null or ...)" lets one query serve every filter combination.
     * Customers' login users are excluded: they are managed in the customer module.
     */
    @Query("""
            select u from User u
            where u.tenantId = :tenantId
              and u.role in :roles
              and (:role is null or u.role = :role)
              and (:status is null or u.status = :status)
            """)
    Page<User> searchEmployees(@Param("tenantId") UUID tenantId,
                               @Param("roles") Collection<UserRole> roles,
                               @Param("role") UserRole role,
                               @Param("status") UserStatus status,
                               Pageable pageable);

    /**
     * SELECT ... FOR UPDATE on every active ADMIN of the tenant. Two admins disabling each other at the same moment
     * are serialized: the second transaction waits, re-reads, sees only one admin left, and is refused.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select u from User u
            where u.tenantId = :tenantId
              and u.role = com.opspilot.user.UserRole.ADMIN
              and u.status = com.opspilot.user.UserStatus.ACTIVE
            """)
    List<User> lockActiveAdmins(@Param("tenantId") UUID tenantId);
}
