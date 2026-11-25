package com.opspilot.workorder;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.QueryHint;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Read-only queries on blocked technician time. Writes go through the WorkOrder aggregate. */
interface AssignmentRepository extends Repository<WorkOrderAssignment, UUID> {

    /**
     * Blocking rows of these technicians that overlap [start, end), on jobs OTHER than excludeWorkOrderId.
     * flushMode COMMIT: don't flush our own pending changes first; otherwise the exclusion constraint would fire during
     * this check and we'd lose the friendly message. Other jobs' rows are already in the database either way.
     */
    @QueryHints(@QueryHint(name = "org.hibernate.flushMode", value = "COMMIT"))
    @Query("""
            select a from WorkOrderAssignment a
            where a.tenantId = :tenantId
              and a.technicianId in :technicianIds
              and a.workOrder.id <> :excludeWorkOrderId
              and a.busyStart < :end and a.busyEnd > :start
            """)
    List<WorkOrderAssignment> overlapping(@Param("tenantId") UUID tenantId,
                                          @Param("technicianIds") Collection<UUID> technicianIds,
                                          @Param("excludeWorkOrderId") UUID excludeWorkOrderId,
                                          @Param("start") Instant start,
                                          @Param("end") Instant end);

    /** Technicians busy at any moment of [start, end). */
    @Query("""
            select distinct a.technicianId from WorkOrderAssignment a
            where a.tenantId = :tenantId and a.busyStart < :end and a.busyEnd > :start
            """)
    List<UUID> busyTechnicians(@Param("tenantId") UUID tenantId, @Param("start") Instant start,
                               @Param("end") Instant end);
}
