package com.opspilot.workorder;

import java.net.URI;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.workorder.dto.AssignTechniciansRequest;
import com.opspilot.workorder.dto.CancelWorkOrderRequest;
import com.opspilot.workorder.dto.ConvertServiceRequest;
import com.opspilot.workorder.dto.CreateWorkOrderRequest;
import com.opspilot.workorder.dto.UpdateWorkOrderRequest;
import com.opspilot.workorder.dto.Views.WorkOrderResponse;

/** Staff side: ADMIN and MANAGER (D-027). Contract: API_DOCUMENTATION.md section 10. */
@RestController
@RequestMapping("/api/v1/work-orders")
@PreAuthorize("hasRole('MANAGER')")
public class WorkOrderController {

    private final WorkOrderService service;

    public WorkOrderController(WorkOrderService service) {
        this.service = service;
    }

    @PostMapping
    public ResponseEntity<WorkOrderResponse> createPlanned(@Valid @RequestBody CreateWorkOrderRequest body) {
        return created(service.createPlanned(body));
    }

    @PostMapping("/from-service-request")
    public ResponseEntity<WorkOrderResponse> fromServiceRequest(@Valid @RequestBody ConvertServiceRequest body) {
        return created(service.createFromServiceRequest(body.serviceRequestId(), body.technicianIds()));
    }

    @GetMapping
    public PageResponse<WorkOrderResponse> list(@RequestParam(required = false) UUID customerId,
                                                @RequestParam(required = false) WorkOrderStatus status,
                                                @RequestParam(required = false) UUID technicianId,
                                                @RequestParam(required = false) String q,
                                                @PageableDefault(size = 20) Pageable pageable) {
        return service.list(customerId, status, technicianId, q, pageable);
    }

    @GetMapping("/{id}")
    public WorkOrderResponse get(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/{id}")
    public WorkOrderResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateWorkOrderRequest body) {
        return service.update(id, body);
    }

    @PostMapping("/{id}/assignments")
    public WorkOrderResponse assign(@PathVariable UUID id, @Valid @RequestBody AssignTechniciansRequest body) {
        return service.assign(id, body.technicianIds());
    }

    @DeleteMapping("/{id}/assignments/{technicianId}")
    public WorkOrderResponse unassign(@PathVariable UUID id, @PathVariable UUID technicianId) {
        return service.unassign(id, technicianId);
    }

    @PostMapping("/{id}/cancel")
    public WorkOrderResponse cancel(@PathVariable UUID id, @Valid @RequestBody CancelWorkOrderRequest body) {
        return service.cancel(id, body.version(), body.reason());
    }

    private static ResponseEntity<WorkOrderResponse> created(WorkOrderResponse response) {
        return ResponseEntity.created(URI.create("/api/v1/work-orders/" + response.id())).body(response);
    }
}
