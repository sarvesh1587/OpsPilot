package com.opspilot.customer;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Tenant-scoped by design (D-023): bare Repository, every read takes a tenantId. */
interface CustomerRepository extends Repository<Customer, UUID> {

    Customer saveAndFlush(Customer customer);

    Optional<Customer> findByIdAndTenantId(UUID id, UUID tenantId);

    List<Customer> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /**
     * Optional filters. q matches part of the name, case-insensitive; the caller has already lower-cased it and
     * wrapped it in % (passing null skips the filter).
     */
    @Query("""
            select c from Customer c
            where c.tenantId = :tenantId
              and (:type is null or c.type = :type)
              and (:status is null or c.status = :status)
              and (:namePattern is null or lower(c.name) like :namePattern escape '\\')
            """)
    Page<Customer> search(@Param("tenantId") UUID tenantId,
                          @Param("type") CustomerType type,
                          @Param("status") CustomerStatus status,
                          @Param("namePattern") String namePattern,
                          Pageable pageable);
}
