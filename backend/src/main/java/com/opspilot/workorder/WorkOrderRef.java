package com.opspilot.workorder;

import java.util.UUID;

/** Minimal read-only view of a work order for other modules (inventory, billing). */
public record WorkOrderRef(UUID id, String reference, UUID customerId, WorkOrderStatus status) {

    static WorkOrderRef from(WorkOrder w) {
        return new WorkOrderRef(w.getId(), w.reference(), w.getCustomerId(), w.getStatus());
    }
}
