package com.opspilot.asset.dto;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.opspilot.asset.Asset;
import com.opspilot.asset.AssetStatus;
import com.opspilot.customer.CustomerRef;

public record AssetResponse(
        UUID id,
        CustomerSummary customer,
        String name,
        String category,
        String manufacturer,
        String model,
        String serialNumber,
        LocalDate installedOn,
        LocalDate warrantyExpiresOn,
        String location,
        String notes,
        AssetStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version) {

    /** customer may be null only if the lookup map misses it, which the composite FK makes impossible. */
    public static AssetResponse from(Asset a, CustomerRef customer) {
        return new AssetResponse(a.getId(),
                new CustomerSummary(a.getCustomerId(), customer == null ? null : customer.name()),
                a.getName(), a.getCategory(), a.getManufacturer(), a.getModel(), a.getSerialNumber(),
                a.getInstalledOn(), a.getWarrantyExpiresOn(), a.getLocation(), a.getNotes(), a.getStatus(),
                a.getCreatedAt(), a.getUpdatedAt(), a.getVersion());
    }

    public record CustomerSummary(UUID id, String name) {
    }
}
