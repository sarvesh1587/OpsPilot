package com.opspilot.workorder;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ResourceNotFoundException;

/** Public API of the work order module for other modules. MANDATORY: always inside the caller's transaction. */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class WorkOrderDirectory {

    private final WorkOrderRepository workOrders;

    WorkOrderDirectory(WorkOrderRepository workOrders) {
        this.workOrders = workOrders;
    }

    /** Staff: any work order of the organization. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public WorkOrderRef require(UUID tenantId, UUID workOrderId) {
        return workOrders.findByIdAndTenantId(workOrderId, tenantId)
                .map(WorkOrderRef::from)
                .orElseThrow(() -> new ResourceNotFoundException("Work order", workOrderId));
    }

    /** Batch lookup for lists (no N+1). Unknown or foreign ids are simply absent. */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public Map<UUID, WorkOrderRef> findAll(UUID tenantId, Collection<UUID> ids) {
        if (ids.isEmpty()) {
            return Collections.emptyMap();
        }
        return workOrders.findByTenantIdAndIdIn(tenantId, ids).stream().map(WorkOrderRef::from)
                .collect(Collectors.toMap(WorkOrderRef::id, Function.identity()));
    }

    /** Technician read access: only while they are on the job (same 404 rule as TechnicianWorkService, D-033). */
    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public WorkOrderRef requireVisibleTo(UUID tenantId, UUID workOrderId, UUID technicianId) {
        return workOrders.findByIdAndTenantId(workOrderId, tenantId)
                .filter(w -> w.assignmentOf(technicianId).map(a -> a.getStatus().isOnJob()).orElse(false))
                .map(WorkOrderRef::from)
                .orElseThrow(() -> new ResourceNotFoundException("Work order", workOrderId));
    }

    /**
     * Locks the work order row (same lock as start/complete) and checks the technician may record parts on it:
     * on the job, ACCEPTED, job IN_PROGRESS. Holding the lock until commit means parts can't be added to a job that is
     * being completed at the same moment, and two returns can't both pass the "not more than issued" check.
     */
    public WorkOrderRef lockForPartsUse(UUID tenantId, UUID workOrderId, UUID technicianId) {
        WorkOrder w = workOrders.findForUpdate(workOrderId, tenantId)
                .filter(x -> x.assignmentOf(technicianId).map(a -> a.getStatus().isOnJob()).orElse(false))
                .orElseThrow(() -> new ResourceNotFoundException("Work order", workOrderId));
        if (w.assignmentOf(technicianId).map(a -> a.getStatus() != AssignmentStatus.ACCEPTED).orElse(true)) {
            throw new BusinessRuleViolationException("Accept the job before recording parts");
        }
        if (w.getStatus() != WorkOrderStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException("Parts can only be recorded while the job is IN_PROGRESS; "
                    + w.reference() + " is " + w.getStatus());
        }
        return WorkOrderRef.from(w);
    }
}
