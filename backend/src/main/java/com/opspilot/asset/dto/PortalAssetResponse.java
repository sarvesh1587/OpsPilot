package com.opspilot.asset.dto;

import java.time.LocalDate;
import java.util.UUID;

import com.opspilot.asset.Asset;
import com.opspilot.asset.AssetStatus;

/** What the customer sees about their own equipment: no internal notes, no audit fields. */
public record PortalAssetResponse(
        UUID id,
        String name,
        String category,
        String manufacturer,
        String model,
        String serialNumber,
        LocalDate installedOn,
        LocalDate warrantyExpiresOn,
        String location,
        AssetStatus status) {

    public static PortalAssetResponse from(Asset a) {
        return new PortalAssetResponse(a.getId(), a.getName(), a.getCategory(), a.getManufacturer(), a.getModel(),
                a.getSerialNumber(), a.getInstalledOn(), a.getWarrantyExpiresOn(), a.getLocation(), a.getStatus());
    }
}
