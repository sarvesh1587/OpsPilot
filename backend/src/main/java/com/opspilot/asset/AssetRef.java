package com.opspilot.asset;

import java.util.UUID;

/** Minimal read-only view of an asset for other modules (service requests, work orders). */
public record AssetRef(UUID id, UUID customerId, String name, AssetStatus status, String model, String serialNumber,
                       String location) {

    public boolean isActive() {
        return status == AssetStatus.ACTIVE;
    }

    static AssetRef from(Asset asset) {
        return new AssetRef(asset.getId(), asset.getCustomerId(), asset.getName(), asset.getStatus(), asset.getModel(),
                asset.getSerialNumber(), asset.getLocation());
    }
}
