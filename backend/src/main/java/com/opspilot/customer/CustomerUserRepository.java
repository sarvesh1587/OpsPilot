package com.opspilot.customer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.repository.Repository;

/** Tenant-scoped (D-023). */
interface CustomerUserRepository extends Repository<CustomerUser, UUID> {

    CustomerUser save(CustomerUser link);

    Optional<CustomerUser> findByUserIdAndTenantId(UUID userId, UUID tenantId);

    List<CustomerUser> findByTenantIdAndCustomerId(UUID tenantId, UUID customerId);
}
