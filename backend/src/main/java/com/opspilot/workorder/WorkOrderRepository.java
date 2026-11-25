package com.opspilot.workorder;

import java.time.Instant;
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

/** Tenant-scoped by design (D-023). */
interface WorkOrderRepository extends Repository<WorkOrder, UUID> {

    WorkOrder saveAndFlush(WorkOrder workOrder);

    Optional<WorkOrder> findByIdAndTenantId(UUID id, UUID tenantId);

    List<WorkOrder> findByTenantIdAndIdIn(UUID tenantId, java.util.Collection<UUID> ids);

    /**
     * SELECT ... FOR UPDATE for every change: two technicians pressing "start" (or a manager removing a technician
     * while they accept) are handled one after the other, each seeing the other's result.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select w from WorkOrder w where w.id = :id and w.tenantId = :tenantId")
    Optional<WorkOrder> findForUpdate(@Param("id") UUID id, @Param("tenantId") UUID tenantId);

    boolean existsByTenantIdAndServiceRequestId(UUID tenantId, UUID serviceRequestId);

    Optional<WorkOrder> findByIdAndTenantIdAndCustomerId(UUID id, UUID tenantId, UUID customerId);

    @Query("""
            select w from WorkOrder w
            where w.tenantId = :tenantId
              and (:customerId is null or w.customerId = :customerId)
              and (:status is null or w.status = :status)
              and (:technicianId is null or exists (
                    select 1 from WorkOrderAssignment a
                    where a.workOrder = w and a.technicianId = :technicianId
                      and a.status in (com.opspilot.workorder.AssignmentStatus.PENDING,
                                       com.opspilot.workorder.AssignmentStatus.ACCEPTED)))
              and (:pattern is null or lower(w.title) like :pattern escape '\\' or w.workOrderNumber = :number)
            """)
    Page<WorkOrder> search(@Param("tenantId") UUID tenantId,
                           @Param("customerId") UUID customerId,
                           @Param("status") WorkOrderStatus status,
                           @Param("technicianId") UUID technicianId,
                           @Param("pattern") String pattern,
                           @Param("number") long number,
                           Pageable pageable);

    /** Calendar: scheduled jobs overlapping [from, to), optionally only those a technician is on. */
    @Query("""
            select w from WorkOrder w
            where w.tenantId = :tenantId
              and w.scheduledStart < :to and w.scheduledEnd > :from
              and w.status <> com.opspilot.workorder.WorkOrderStatus.CANCELLED
              and (:technicianId is null or exists (
                    select 1 from WorkOrderAssignment a
                    where a.workOrder = w and a.technicianId = :technicianId
                      and a.status in (com.opspilot.workorder.AssignmentStatus.PENDING,
                                       com.opspilot.workorder.AssignmentStatus.ACCEPTED)))
            order by w.scheduledStart
            """)
    List<WorkOrder> calendar(@Param("tenantId") UUID tenantId, @Param("from") Instant from, @Param("to") Instant to,
                             @Param("technicianId") UUID technicianId);
}
