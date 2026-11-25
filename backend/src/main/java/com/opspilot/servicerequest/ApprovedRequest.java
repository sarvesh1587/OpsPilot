package com.opspilot.servicerequest;

import java.util.UUID;

/** What the work order module copies from an APPROVED service request. */
public record ApprovedRequest(UUID id, String reference, UUID customerId, UUID assetId, String title,
                              String description, String priority) {
}
