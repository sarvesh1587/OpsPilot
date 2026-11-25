package com.opspilot.asset;

import java.util.List;
import java.util.UUID;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.asset.dto.PortalAssetResponse;

/** A CUSTOMER login's own equipment. The customer is worked out from the token, never from the URL. */
@RestController
@RequestMapping("/api/v1/portal/assets")
@PreAuthorize("hasRole('CUSTOMER')")
public class AssetPortalController {

    private final AssetService assetService;

    public AssetPortalController(AssetService assetService) {
        this.assetService = assetService;
    }

    @GetMapping
    public List<PortalAssetResponse> myAssets() {
        return assetService.myAssets();
    }

    @GetMapping("/{id}")
    public PortalAssetResponse myAsset(@PathVariable UUID id) {
        return assetService.myAsset(id);
    }
}
