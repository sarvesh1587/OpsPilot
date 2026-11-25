package com.opspilot.tenant;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.tenant.dto.CreateTenantRequest;
import com.opspilot.tenant.dto.TenantOnboardingResponse;
import com.opspilot.tenant.dto.TenantResponse;
import com.opspilot.tenant.dto.UpdateTenantStatusRequest;

/**
 * SUPER_ADMIN endpoints for organizations. The "/api/v1/platform/**" URL rule in SecurityConfig already
 * requires ROLE_SUPER_ADMIN, so no annotation is repeated here. Contract: API_DOCUMENTATION.md section 4.
 */
@RestController
@RequestMapping("/api/v1/platform/tenants")
public class PlatformTenantController {

    private final TenantService tenantService;

    public PlatformTenantController(TenantService tenantService) {
        this.tenantService = tenantService;
    }

    /** 201 Created + Location header pointing at the new resource (REST convention). */
    @PostMapping
    public ResponseEntity<TenantOnboardingResponse> create(@Valid @RequestBody CreateTenantRequest request) {
        TenantOnboardingResponse response = tenantService.create(request);
        return ResponseEntity.created(URI.create("/api/v1/platform/tenants/" + response.tenant().id()))
                .header("Cache-Control", "no-store") // response contains a one-time secret link
                .body(response);
    }

    @GetMapping
    public PageResponse<TenantResponse> list(@RequestParam(required = false) TenantStatus status,
                                             @PageableDefault(size = 20) Pageable pageable) {
        return tenantService.list(status, pageable);
    }

    @GetMapping("/{id}")
    public TenantResponse get(@PathVariable UUID id) {
        return tenantService.get(id);
    }

    @PatchMapping("/{id}/status")
    public TenantResponse updateStatus(@PathVariable UUID id, @Valid @RequestBody UpdateTenantStatusRequest request) {
        return tenantService.updateStatus(id, request);
    }
}
