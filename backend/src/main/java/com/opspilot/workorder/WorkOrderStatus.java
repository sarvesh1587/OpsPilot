package com.opspilot.workorder;

/**
 * OPEN --start--> IN_PROGRESS --complete--> COMPLETED
 * OPEN | IN_PROGRESS --cancel--> CANCELLED
 * Whether technicians have been assigned/accepted is tracked per assignment, not here.
 */
public enum WorkOrderStatus {
    OPEN,
    IN_PROGRESS,
    COMPLETED,
    CANCELLED;

    public boolean isFinished() {
        return this == COMPLETED || this == CANCELLED;
    }
}
