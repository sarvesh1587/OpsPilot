package com.opspilot.workorder;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Facts the work order module announces. Published inside the changing transaction; listeners (notifications) run in
 * the same transaction, so a rolled-back change never leaves a notification behind (D-040).
 */
public final class WorkOrderEvents {

    private WorkOrderEvents() {
    }

    public record TechniciansAssigned(UUID tenantId, UUID workOrderId, String reference, String title,
                                      List<UUID> technicianIds) {
    }

    public record Scheduled(UUID tenantId, UUID workOrderId, String reference, String title, Instant start, Instant end,
                            List<UUID> technicianIds) {
    }

    public record Completed(UUID tenantId, UUID workOrderId, String reference, String title, UUID customerId) {
    }
}
