package com.opspilot.workorder;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.persistence.BaseEntity;

/**
 * The job itself. Aggregate root: assignments are changed only through this class, and every change to the job or its
 * assignments is made while holding a row lock on the work order (see WorkOrderRepository.findForUpdate).
 */
@Getter
@Entity
@Table(name = "work_orders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkOrder extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "work_order_number", nullable = false, updatable = false)
    private long workOrderNumber;

    @Column(name = "service_request_id", updatable = false)
    private UUID serviceRequestId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "asset_id", updatable = false)
    private UUID assetId;

    @Column(nullable = false, length = 150)
    private String title;

    @Column(nullable = false, length = 4000)
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkOrderPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private WorkOrderStatus status;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "completion_notes", length = 4000)
    private String completionNotes;

    @Column(name = "cancellation_reason", length = 1000)
    private String cancellationReason;

    @Column(name = "scheduled_start")
    private Instant scheduledStart;

    @Column(name = "scheduled_end")
    private Instant scheduledEnd;

    @OneToMany(mappedBy = "workOrder", cascade = CascadeType.ALL)
    @OrderBy("assignedAt")
    @Getter(AccessLevel.NONE)
    private List<WorkOrderAssignment> assignments = new ArrayList<>();

    private WorkOrder(UUID tenantId, long number, UUID serviceRequestId, UUID customerId, UUID assetId, String title,
                      String description, WorkOrderPriority priority) {
        this.tenantId = Objects.requireNonNull(tenantId);
        this.workOrderNumber = number;
        this.serviceRequestId = serviceRequestId;
        this.customerId = Objects.requireNonNull(customerId);
        this.assetId = assetId;
        this.title = title.trim();
        this.description = description.trim();
        this.priority = Objects.requireNonNull(priority);
        this.status = WorkOrderStatus.OPEN;
    }

    public static WorkOrder open(UUID tenantId, long number, UUID serviceRequestId, UUID customerId, UUID assetId,
                                 String title, String description, WorkOrderPriority priority) {
        return new WorkOrder(tenantId, number, serviceRequestId, customerId, assetId, title, description, priority);
    }

    public String reference() {
        return "WO-%06d".formatted(workOrderNumber);
    }

    public List<WorkOrderAssignment> assignments() {
        return Collections.unmodifiableList(assignments);
    }

    public Optional<WorkOrderAssignment> assignmentOf(UUID technicianId) {
        return assignments.stream().filter(a -> a.getTechnicianId().equals(technicianId)).findFirst();
    }

    // ---------------- staff ----------------

    public void edit(String title, String description, WorkOrderPriority priority) {
        requireNotFinished("edited");
        this.title = title.trim();
        this.description = description.trim();
        this.priority = Objects.requireNonNull(priority);
    }

    /** Adds the technician, or re-invites one who declined / was removed. Already on the job -> 409-style rule error. */
    public void assign(UUID technicianId, UUID by, Instant at) {
        requireNotFinished("assigned");
        Optional<WorkOrderAssignment> existing = assignmentOf(technicianId);
        if (existing.isPresent()) {
            if (existing.get().getStatus().isOnJob()) {
                throw new BusinessRuleViolationException("Technician is already assigned to " + reference());
            }
            existing.get().reassign(by, at);
        } else {
            assignments.add(new WorkOrderAssignment(this, technicianId, by, at));
        }
        syncBlockedTime();
    }

    public void unassign(UUID technicianId) {
        requireNotFinished("changed");
        WorkOrderAssignment assignment = assignmentOf(technicianId)
                .filter(a -> a.getStatus().isOnJob())
                .orElseThrow(() -> new BusinessRuleViolationException("Technician is not on " + reference()));
        if (status == WorkOrderStatus.IN_PROGRESS && assignment.getStatus() == AssignmentStatus.ACCEPTED
                && acceptedCount() == 1) {
            throw new BusinessRuleViolationException(
                    "Can't remove the only technician from a job in progress. Assign someone else first, or cancel it.");
        }
        assignment.remove();
        syncBlockedTime();
    }

    public void cancel(String reason) {
        requireNotFinished("cancelled");
        this.status = WorkOrderStatus.CANCELLED;
        this.cancellationReason = reason.trim();
        syncBlockedTime();
    }

    /** Plan (or move) the visit. Every technician on the job is blocked for exactly this window. */
    public void schedule(Instant start, Instant end) {
        requireNotFinished("scheduled");
        if (!end.isAfter(start)) {
            throw new IllegalArgumentException("end must be after start");
        }
        this.scheduledStart = start;
        this.scheduledEnd = end;
        syncBlockedTime();
    }

    public void unschedule() {
        requireNotFinished("changed");
        this.scheduledStart = null;
        this.scheduledEnd = null;
        syncBlockedTime();
    }

    public boolean isScheduled() {
        return scheduledStart != null;
    }

    // ---------------- technician ----------------

    public void accept(UUID technicianId, Instant at) {
        requireNotFinished("accepted");
        onJob(technicianId).accept(at);
    }

    public void decline(UUID technicianId, String reason, Instant at) {
        if (status != WorkOrderStatus.OPEN) {
            throw new BusinessRuleViolationException("A job can only be declined before it starts; " + reference()
                    + " is " + status);
        }
        onJob(technicianId).decline(reason, at);
        syncBlockedTime();
    }

    public void start(UUID technicianId, Instant at) {
        requireAccepted(technicianId);
        if (status != WorkOrderStatus.OPEN) {
            throw new BusinessRuleViolationException("Only OPEN jobs can be started; " + reference() + " is " + status);
        }
        this.status = WorkOrderStatus.IN_PROGRESS;
        this.startedAt = at;
    }

    public void complete(UUID technicianId, String notes, Instant at) {
        requireAccepted(technicianId);
        if (status != WorkOrderStatus.IN_PROGRESS) {
            throw new BusinessRuleViolationException("Only jobs IN_PROGRESS can be completed; " + reference()
                    + " is " + status);
        }
        this.status = WorkOrderStatus.COMPLETED;
        this.completedAt = at;
        this.completionNotes = notes.trim();
        syncBlockedTime();
    }

    // ---------------- helpers ----------------

    /**
     * The single place that decides whether a technician's time is blocked: on the job (PENDING/ACCEPTED), job
     * scheduled, job not finished. Called after every change, so the copy can't drift from the job.
     */
    private void syncBlockedTime() {
        boolean blocking = isScheduled() && !status.isFinished();
        for (WorkOrderAssignment a : assignments) {
            if (blocking && a.getStatus().isOnJob()) {
                a.blockTime(scheduledStart, scheduledEnd);
            } else {
                a.blockTime(null, null);
            }
        }
    }

    private WorkOrderAssignment onJob(UUID technicianId) {
        return assignmentOf(technicianId)
                .filter(a -> a.getStatus().isOnJob())
                .orElseThrow(() -> new BusinessRuleViolationException("You are not assigned to " + reference()));
    }

    private void requireAccepted(UUID technicianId) {
        WorkOrderAssignment assignment = onJob(technicianId);
        if (assignment.getStatus() != AssignmentStatus.ACCEPTED) {
            throw new BusinessRuleViolationException("Accept the job before working on it");
        }
    }

    private long acceptedCount() {
        return assignments.stream().filter(a -> a.getStatus() == AssignmentStatus.ACCEPTED).count();
    }

    private void requireNotFinished(String action) {
        if (status.isFinished()) {
            throw new BusinessRuleViolationException(reference() + " is " + status + " and can't be " + action);
        }
    }
}
