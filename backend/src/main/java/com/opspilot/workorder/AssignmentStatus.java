package com.opspilot.workorder;

/**
 * PENDING --accept--> ACCEPTED
 * PENDING | ACCEPTED --decline--> DECLINED   (only before the job starts)
 * any --remove (staff)--> REMOVED            (row kept for history)
 * DECLINED | REMOVED --assign again--> PENDING
 */
public enum AssignmentStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    REMOVED;

    /** Still on the job: can see it and (once accepted) work on it. */
    public boolean isOnJob() {
        return this == PENDING || this == ACCEPTED;
    }
}
