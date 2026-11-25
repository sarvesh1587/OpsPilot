package com.opspilot.servicerequest;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Tenant-scoped by design (D-023). */
interface ServiceRequestRepository extends Repository<ServiceRequest, UUID> {

    ServiceRequest saveAndFlush(ServiceRequest request);

    Optional<ServiceRequest> findByIdAndTenantId(UUID id, UUID tenantId);

    List<ServiceRequest> findByTenantIdAndIdIn(UUID tenantId, Collection<UUID> ids);

    /** Portal: must also belong to the caller's customer. */
    Optional<ServiceRequest> findByIdAndTenantIdAndCustomerId(UUID id, UUID tenantId, UUID customerId);

    /** pattern (escaped, lower-cased, or null) matches the title; number matches SR-000042 / 42 exactly. */
    @Query("""
            select r from ServiceRequest r
            where r.tenantId = :tenantId
              and (:customerId is null or r.customerId = :customerId)
              and (:status is null or r.status = :status)
              and (:priority is null or r.priority = :priority)
              and (:pattern is null or lower(r.title) like :pattern escape '\\'
                   or r.requestNumber = :number)
            """)
    Page<ServiceRequest> search(@Param("tenantId") UUID tenantId,
                                @Param("customerId") UUID customerId,
                                @Param("status") ServiceRequestStatus status,
                                @Param("priority") ServiceRequestPriority priority,
                                @Param("pattern") String pattern,
                                @Param("number") long number,
                                Pageable pageable);
}
