package com.opspilot.user;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/**
 * TENANT SAFETY NOTE: inherited methods such as findById(id) are NOT tenant-scoped.
 * Feature code must use the tenant-aware methods below; how this is enforced automatically
 * (explicit tenantId vs Hibernate @TenantId vs Row-Level Security) is decided in Milestone 3.
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /** Tenant user login and "is this email taken in this organization?". Pass a normalized email. */
    Optional<User> findByTenantIdAndEmail(UUID tenantId, String email);

    boolean existsByTenantIdAndEmail(UUID tenantId, String email);

    /** Load a user only if it belongs to the given tenant (cross-tenant reads return empty -> 404). */
    Optional<User> findByIdAndTenantId(UUID id, UUID tenantId);

    /** SUPER_ADMIN login (tenant_id IS NULL). */
    Optional<User> findByTenantIdIsNullAndEmail(String email);
}
