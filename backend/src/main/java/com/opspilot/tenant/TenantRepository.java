package com.opspilot.tenant;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

/** Platform-level repository: only SUPER_ADMIN features and the login flow use it. */
public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    /** Login: "which organization is 'coolair'?" Uses the uq_tenants_code index. */
    Optional<Tenant> findByCode(String code);

    boolean existsByCode(String code);

    /** Platform list filtered by status; Spring Data adds LIMIT/OFFSET and a COUNT query from the Pageable. */
    Page<Tenant> findAllByStatus(TenantStatus status, Pageable pageable);
}
