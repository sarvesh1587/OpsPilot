package com.opspilot.workorder;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.stereotype.Component;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.user.EmployeeDirectory;
import com.opspilot.user.EmployeeRef;

/**
 * Friendly double-booking check BEFORE saving ("Tara is already booked on WO-000003 at that time").
 * The real guarantee is the exclusion constraint ex_wo_assignments_no_double_booking: if two managers book Tara at the
 * same moment, both pass this check, and PostgreSQL rejects the second commit (which becomes a 409 as well).
 */
@Component
class SchedulingGuard {

    private final AssignmentRepository assignments;
    private final EmployeeDirectory employees;

    SchedulingGuard(AssignmentRepository assignments, EmployeeDirectory employees) {
        this.assignments = assignments;
        this.employees = employees;
    }

    void requireTechniciansFree(WorkOrder workOrder) {
        if (!workOrder.isScheduled() || workOrder.getStatus().isFinished()) {
            return;
        }
        List<UUID> onJob = workOrder.assignments().stream()
                .filter(a -> a.getStatus().isOnJob())
                .map(WorkOrderAssignment::getTechnicianId)
                .toList();
        if (onJob.isEmpty()) {
            return;
        }
        List<WorkOrderAssignment> clashes = assignments.overlapping(workOrder.getTenantId(), onJob, workOrder.getId(),
                workOrder.getScheduledStart(), workOrder.getScheduledEnd());
        if (!clashes.isEmpty()) {
            WorkOrderAssignment clash = clashes.get(0);
            Map<UUID, EmployeeRef> names = employees.findAll(workOrder.getTenantId(), List.of(clash.getTechnicianId()));
            String who = names.containsKey(clash.getTechnicianId()) ? names.get(clash.getTechnicianId()).fullName()
                    : "A technician";
            throw new ConflictException(who + " is already booked on " + clash.getWorkOrder().reference()
                    + " at that time");
        }
    }
}
