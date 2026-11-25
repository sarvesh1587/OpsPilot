package com.opspilot.servicerequest;

import java.util.UUID;

/** A request was approved or rejected. reason is set only for rejections. */
public record ServiceRequestReviewedEvent(UUID tenantId, UUID serviceRequestId, String reference, String title,
                                          UUID customerId, boolean approved, String reason) {
}
