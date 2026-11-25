package com.opspilot.servicerequest.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.opspilot.asset.AssetRef;
import com.opspilot.servicerequest.ServiceRequest;
import com.opspilot.servicerequest.ServiceRequestPriority;
import com.opspilot.servicerequest.ServiceRequestStatus;

/** Customer view: no internal user ids. version is included so the customer can cancel. */
public record PortalServiceRequestResponse(
        UUID id,
        String reference,
        ServiceRequestResponse.Ref asset,
        String title,
        String description,
        ServiceRequestPriority priority,
        ServiceRequestStatus status,
        LocalDate preferredDate,
        Instant reviewedAt,
        String rejectionReason,
        Instant createdAt,
        long version) {

    public static PortalServiceRequestResponse from(ServiceRequest r, AssetRef asset) {
        return new PortalServiceRequestResponse(r.getId(), r.reference(),
                r.getAssetId() == null ? null
                        : new ServiceRequestResponse.Ref(r.getAssetId(), asset == null ? null : asset.name()),
                r.getTitle(), r.getDescription(), r.getPriority(), r.getStatus(), r.getPreferredDate(),
                r.getReviewedAt(), r.getRejectionReason(), r.getCreatedAt(), r.getVersion());
    }
}
