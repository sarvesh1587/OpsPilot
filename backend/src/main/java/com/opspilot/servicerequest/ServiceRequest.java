package com.opspilot.servicerequest;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.persistence.BaseEntity;

/**
 * A customer's request for service. The status rules (state machine) live HERE, in one place: services call
 * approve/reject/cancel and can't set a status directly.
 */
@Getter
@Entity
@Table(name = "service_requests")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ServiceRequest extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "request_number", nullable = false, updatable = false)
    private long requestNumber;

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
    private ServiceRequestPriority priority;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ServiceRequestStatus status;

    @Column(name = "preferred_date")
    private LocalDate preferredDate;

    @Column(name = "raised_by", nullable = false, updatable = false)
    private UUID raisedBy;

    @Column(name = "reviewed_by")
    private UUID reviewedBy;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "rejection_reason", length = 1000)
    private String rejectionReason;

    private ServiceRequest(UUID tenantId, long requestNumber, UUID customerId, UUID assetId, String title,
                           String description, ServiceRequestPriority priority, LocalDate preferredDate,
                           UUID raisedBy) {
        this.tenantId = Objects.requireNonNull(tenantId);
        this.requestNumber = requestNumber;
        this.customerId = Objects.requireNonNull(customerId);
        this.assetId = assetId;
        this.title = title.trim();
        this.description = description.trim();
        this.priority = Objects.requireNonNull(priority);
        this.preferredDate = preferredDate;
        this.raisedBy = Objects.requireNonNull(raisedBy);
        this.status = ServiceRequestStatus.SUBMITTED;
    }

    public static ServiceRequest submit(UUID tenantId, long requestNumber, UUID customerId, UUID assetId,
                                        String title, String description, ServiceRequestPriority priority,
                                        LocalDate preferredDate, UUID raisedBy) {
        return new ServiceRequest(tenantId, requestNumber, customerId, assetId, title, description, priority,
                preferredDate, raisedBy);
    }

    /** "SR-000042": what people say on the phone. Derived, not stored. */
    public String reference() {
        return "SR-%06d".formatted(requestNumber);
    }

    /** Staff may adjust the priority while approving (the customer's "URGENT" isn't always urgent). */
    public void approve(UUID reviewer, Instant at, ServiceRequestPriority newPriority) {
        requireSubmitted("approved");
        this.status = ServiceRequestStatus.APPROVED;
        this.reviewedBy = Objects.requireNonNull(reviewer);
        this.reviewedAt = Objects.requireNonNull(at);
        if (newPriority != null) {
            this.priority = newPriority;
        }
    }

    public void reject(UUID reviewer, Instant at, String reason) {
        requireSubmitted("rejected");
        if (reason == null || reason.isBlank()) {
            throw new IllegalArgumentException("A rejection needs a reason");
        }
        this.status = ServiceRequestStatus.REJECTED;
        this.reviewedBy = Objects.requireNonNull(reviewer);
        this.reviewedAt = Objects.requireNonNull(at);
        this.rejectionReason = reason.trim();
    }

    public void cancel() {
        requireSubmitted("cancelled");
        this.status = ServiceRequestStatus.CANCELLED;
    }

    private void requireSubmitted(String action) {
        if (status != ServiceRequestStatus.SUBMITTED) {
            throw new BusinessRuleViolationException(
                    "Only SUBMITTED requests can be " + action + "; this one is " + status);
        }
    }
}
