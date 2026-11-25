package com.opspilot.servicerequest;

/**
 * SUBMITTED -> APPROVED | REJECTED   (staff decision)
 * SUBMITTED -> CANCELLED             (customer or staff withdraws it)
 * APPROVED requests become work orders in Milestone 8.
 */
public enum ServiceRequestStatus {
    SUBMITTED,
    APPROVED,
    REJECTED,
    CANCELLED
}
