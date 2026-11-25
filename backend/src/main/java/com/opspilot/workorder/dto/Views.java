package com.opspilot.workorder.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.opspilot.customer.CustomerContact;
import com.opspilot.workorder.AssignmentStatus;
import com.opspilot.workorder.WorkOrderPriority;
import com.opspilot.workorder.WorkOrderStatus;

/**
 * Response shapes for the three audiences. Kept together because they share small parts.
 * Staff see everything; a technician sees the site contact and their own assignment; a customer sees progress only.
 */
public final class Views {

    private Views() {
    }

    public record Ref(UUID id, String name) {
    }

    public record AssetInfo(UUID id, String name, String model, String serialNumber, String location) {
    }

    public record AssignmentView(Ref technician, AssignmentStatus status, String declineReason, Instant assignedAt,
                                 Instant respondedAt) {
    }

    /** Staff (ADMIN, MANAGER). */
    public record WorkOrderResponse(UUID id, String reference, Ref serviceRequest, Ref customer, AssetInfo asset,
                                    String title, String description, WorkOrderPriority priority,
                                    WorkOrderStatus status, Instant scheduledStart, Instant scheduledEnd,
                                    List<AssignmentView> assignments, Instant startedAt,
                                    Instant completedAt, String completionNotes, String cancellationReason,
                                    Instant createdAt, Instant updatedAt, long version) {
    }

    /** Technician list row. */
    public record TechnicianJobSummary(UUID id, String reference, String customerName, String assetName, String title,
                                       WorkOrderPriority priority, WorkOrderStatus status, Instant scheduledStart,
                                       Instant scheduledEnd, AssignmentStatus myAssignment) {
    }

    /** Technician detail: where to go, who to call, who else is on the job. */
    public record TechnicianJob(UUID id, String reference, CustomerContact customer, AssetInfo asset, String title,
                                String description, WorkOrderPriority priority, WorkOrderStatus status,
                                Instant scheduledStart, Instant scheduledEnd, AssignmentStatus myAssignment,
                                List<Ref> teammates, Instant startedAt,
                                Instant completedAt, String completionNotes) {
    }

    /** Customer portal. */
    public record PortalWorkOrder(UUID id, String reference, String serviceRequestReference, Ref asset, String title,
                                  WorkOrderStatus status, Instant scheduledStart, Instant scheduledEnd,
                                  List<String> technicians, Instant startedAt,
                                  Instant completedAt, String completionNotes, Instant createdAt) {
    }

    /** One block on the calendar. */
    public record CalendarEntry(UUID workOrderId, String reference, String title, WorkOrderPriority priority,
                                WorkOrderStatus status, Ref customer, Instant start, Instant end,
                                List<Ref> technicians) {
    }
}
