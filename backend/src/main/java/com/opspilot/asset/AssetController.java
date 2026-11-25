package com.opspilot.asset;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.asset.dto.AssetRequest;
import com.opspilot.asset.dto.AssetResponse;
import com.opspilot.asset.dto.UpdateAssetRequest;
import com.opspilot.asset.dto.VersionRequest;
import com.opspilot.common.web.PageResponse;

/** Staff-side assets: ADMIN and MANAGER, same as customers (D-027). Contract: API_DOCUMENTATION.md section 8. */
@RestController
@RequestMapping("/api/v1/assets")
@PreAuthorize("hasRole('MANAGER')")
public class AssetController {

    private final AssetService assetService;

    public AssetController(AssetService assetService) {
        this.assetService = assetService;
    }

    @PostMapping
    public ResponseEntity<AssetResponse> create(@Valid @RequestBody AssetRequest request) {
        AssetResponse created = assetService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/assets/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<AssetResponse> list(@RequestParam(required = false) UUID customerId,
                                            @RequestParam(required = false) AssetStatus status,
                                            @RequestParam(required = false) String category,
                                            @RequestParam(required = false) String q,
                                            @PageableDefault(size = 20) Pageable pageable) {
        return assetService.list(customerId, status, category, q, pageable);
    }

    @GetMapping("/{id}")
    public AssetResponse get(@PathVariable UUID id) {
        return assetService.get(id);
    }

    @PutMapping("/{id}")
    public AssetResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateAssetRequest request) {
        return assetService.update(id, request);
    }

    @PostMapping("/{id}/retire")
    public AssetResponse retire(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return assetService.retire(id, request.version());
    }

    @PostMapping("/{id}/reactivate")
    public AssetResponse reactivate(@PathVariable UUID id, @Valid @RequestBody VersionRequest request) {
        return assetService.reactivate(id, request.version());
    }
}
