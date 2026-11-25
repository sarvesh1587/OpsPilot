package com.opspilot.workorder;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UuidGenerator;
import com.opspilot.common.exception.BusinessRuleViolationException;

/**
 * One technician on one work order. Part of the WorkOrder aggregate: only WorkOrder creates or changes it, so all
 * rules ("can't decline after the job started") are checked in one place.
 */
@Getter
@Entity
@Table(name = "work_order_assignments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkOrderAssignment {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    /** Same module, same aggregate: a real JPA relationship is fine here (D-018 is about crossing modules). */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "work_order_id", nullable = false, updatable = false)
    private WorkOrder workOrder;

    @Column(name = "technician_id", nullable = false, updatable = false)
    private UUID technicianId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AssignmentStatus status;

    @Column(name = "decline_reason", length = 1000)
    private String declineReason;

    @Column(name = "assigned_by", nullable = false)
    private UUID assignedBy;

    @Column(name = "assigned_at", nullable = false)
    private Instant assignedAt;

    @Column(name = "responded_at")
    private Instant respondedAt;

    /** Copy of the job's window while this technician is blocked by it (ex_wo_assignments_no_double_booking). */
    @Column(name = "busy_start")
    private Instant busyStart;

    @Column(name = "busy_end")
    private Instant busyEnd;

    WorkOrderAssignment(WorkOrder workOrder, UUID technicianId, UUID assignedBy, Instant at) {
        this.tenantId = workOrder.getTenantId();
        this.workOrder = workOrder;
        this.technicianId = technicianId;
        this.status = AssignmentStatus.PENDING;
        this.assignedBy = assignedBy;
        this.assignedAt = at;
    }

    void reassign(UUID by, Instant at) {
        this.status = AssignmentStatus.PENDING;
        this.declineReason = null;
        this.respondedAt = null;
        this.assignedBy = by;
        this.assignedAt = at;
    }

    void accept(Instant at) {
        if (status != AssignmentStatus.PENDING) {
            throw new BusinessRuleViolationException("Only a PENDING assignment can be accepted; yours is " + status);
        }
        this.status = AssignmentStatus.ACCEPTED;
        this.respondedAt = at;
    }

    void decline(String reason, Instant at) {
        if (!status.isOnJob()) {
            throw new BusinessRuleViolationException("You are not on this job any more");
        }
        this.status = AssignmentStatus.DECLINED;
        this.declineReason = reason.trim();
        this.respondedAt = at;
    }

    void blockTime(Instant start, Instant end) {
        this.busyStart = start;
        this.busyEnd = end;
    }

    void remove() {
        this.status = AssignmentStatus.REMOVED;
        this.declineReason = null;
    }
}
