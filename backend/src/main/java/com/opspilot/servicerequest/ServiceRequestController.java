package com.opspilot.servicerequest;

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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.servicerequest.dto.ApproveRequest;
import com.opspilot.servicerequest.dto.LogServiceRequest;
import com.opspilot.servicerequest.dto.RejectRequest;
import com.opspilot.servicerequest.dto.ServiceRequestResponse;
import com.opspilot.servicerequest.dto.VersionRequest;

/** Staff side: ADMIN and MANAGER (D-027). Contract: API_DOCUMENTATION.md section 9. */
@RestController
@RequestMapping("/api/v1/service-requests")
@PreAuthorize("hasRole('MANAGER')")
public class ServiceRequestController {

    private final ServiceRequestService service;

    public ServiceRequestController(ServiceRequestService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<ServiceRequestResponse> log(@Valid @RequestBody LogServiceRequest body) {
        ServiceRequestResponse created = service.log(body);
        return ResponseEntity.created(URI.create("/api/v1/service-requests/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<ServiceRequestResponse> list(@RequestParam(required = false) UUID customerId,
                                                     @RequestParam(required = false) ServiceRequestStatus status,
                                                     @RequestParam(required = false) ServiceRequestPriority priority,
                                                     @RequestParam(required = false) String q,
                                                     @PageableDefault(size = 20) Pageable pageable) {
        return service.list(customerId, status, priority, q, pageable);
    }

    @GetMapping("/{id}")
    public ServiceRequestResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PostMapping("/{id}/approve")
    public ServiceRequestResponse approve(@PathVariable UUID id, @Valid @RequestBody ApproveRequest body) {
        return service.approve(id, body.version(), body.priority());
    }

    @PostMapping("/{id}/reject")
    public ServiceRequestResponse reject(@PathVariable UUID id, @Valid @RequestBody RejectRequest body) {
        return service.reject(id, body.version(), body.reason());
    }

    @PostMapping("/{id}/cancel")
    public ServiceRequestResponse cancel(@PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return service.cancel(id, body.version());
    }
}
