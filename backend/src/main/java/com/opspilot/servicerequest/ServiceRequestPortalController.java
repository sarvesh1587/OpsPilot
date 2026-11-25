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
import com.opspilot.servicerequest.dto.PortalServiceRequestResponse;
import com.opspilot.servicerequest.dto.RaiseServiceRequest;
import com.opspilot.servicerequest.dto.VersionRequest;

/** CUSTOMER logins: raise, track and cancel their own customer's requests. */
@RestController
@RequestMapping("/api/v1/portal/service-requests")
@PreAuthorize("hasRole('CUSTOMER')")
public class ServiceRequestPortalController {

    private final ServiceRequestService service;

    public ServiceRequestPortalController(ServiceRequestService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<PortalServiceRequestResponse> raise(@Valid @RequestBody RaiseServiceRequest body) {
        PortalServiceRequestResponse created = service.raise(body);
        return ResponseEntity.created(URI.create("/api/v1/portal/service-requests/" + created.id())).body(created);
    }

    @GetMapping
    public PageResponse<PortalServiceRequestResponse> list(@RequestParam(required = false) ServiceRequestStatus status,
                                                           @PageableDefault(size = 20) Pageable pageable) {
        return service.myRequests(status, pageable);
    }

    @GetMapping("/{id}")
    public PortalServiceRequestResponse get(@PathVariable UUID id) {
        return service.myRequest(id);
    }

    @PostMapping("/{id}/cancel")
    public PortalServiceRequestResponse cancel(@PathVariable UUID id, @Valid @RequestBody VersionRequest body) {
        return service.cancelMine(id, body.version());
    }
}
