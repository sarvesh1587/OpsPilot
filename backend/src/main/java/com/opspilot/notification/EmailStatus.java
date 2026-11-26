package com.opspilot.notification;

/** PENDING (waiting or retrying), SENT, FAILED (gave up after the maximum attempts: the dead-letter state). */
public enum EmailStatus {
    PENDING,
    SENT,
    FAILED,
    /** no longer needed (an invitation that was already accepted); not an error */
    CANCELLED
}
