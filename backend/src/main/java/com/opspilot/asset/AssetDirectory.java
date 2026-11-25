package com.opspilot.asset;

import java.util.Collection;
import java.util.Collections;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ResourceNotFoundException;

/** Public, read-only API of the asset module for other modules. Always tenant-scoped; MANDATORY transaction. */
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class AssetDirectory {

    private final AssetRepository assets;

    AssetDirectory(AssetRepository assets) {
        this.assets = assets;
    }

    /** 404 when the asset doesn't exist in this organization. */
    public AssetRef require(UUID tenantId, UUID assetId) {
        return assets.findByIdAndTenantId(assetId, tenantId)
                .map(AssetRef::from)
                .orElseThrow(() -> new ResourceNotFoundException("Asset", assetId));
    }

    public Map<UUID, AssetRef> findAll(UUID tenantId, Collection<UUID> assetIds) {
        if (assetIds.isEmpty()) {
            return Collections.emptyMap(); // not Map.of(): its get(null) throws, and callers look up optional ids
        }
        return assets.findByTenantIdAndIdIn(tenantId, assetIds).stream()
                .map(AssetRef::from)
                .collect(Collectors.toMap(AssetRef::id, Function.identity()));
    }
}
