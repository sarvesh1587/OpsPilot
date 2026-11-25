package com.opspilot.servicerequest.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.opspilot.asset.AssetRef;
import com.opspilot.customer.CustomerRef;
import com.opspilot.servicerequest.ServiceRequest;
import com.opspilot.servicerequest.ServiceRequestPriority;
import com.opspilot.servicerequest.ServiceRequestStatus;

/** Staff view. */
public record ServiceRequestResponse(
        UUID id,
        String reference,
        Ref customer,
        Ref asset,
        String title,
        String description,
        ServiceRequestPriority priority,
        ServiceRequestStatus status,
        LocalDate preferredDate,
        UUID raisedBy,
        UUID reviewedBy,
        Instant reviewedAt,
        String rejectionReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    public static ServiceRequestResponse from(ServiceRequest r, CustomerRef customer, AssetRef asset) {
        return new ServiceRequestResponse(r.getId(), r.reference(),
                new Ref(r.getCustomerId(), customer == null ? null : customer.name()),
                r.getAssetId() == null ? null : new Ref(r.getAssetId(), asset == null ? null : asset.name()),
                r.getTitle(), r.getDescription(), r.getPriority(), r.getStatus(), r.getPreferredDate(),
                r.getRaisedBy(), r.getReviewedBy(), r.getReviewedAt(), r.getRejectionReason(),
                r.getCreatedAt(), r.getUpdatedAt(), r.getVersion());
    }

    public record Ref(UUID id, String name) {
    }
}
