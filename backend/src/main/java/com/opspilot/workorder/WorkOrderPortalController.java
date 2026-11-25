package com.opspilot.workorder;

import java.util.UUID;

import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.workorder.dto.Views.PortalWorkOrder;

@RestController
@RequestMapping("/api/v1/portal/work-orders")
@PreAuthorize("hasRole('CUSTOMER')")
public class WorkOrderPortalController {

    private final PortalWorkOrderService service;

    public WorkOrderPortalController(PortalWorkOrderService service) {
        this.service = service;
    }

    @GetMapping
    public PageResponse<PortalWorkOrder> list(@RequestParam(required = false) WorkOrderStatus status,
                                              @PageableDefault(size = 20) Pageable pageable) {
        return service.myWorkOrders(status, pageable);
    }

    @GetMapping("/{id}")
    public PortalWorkOrder get(@PathVariable UUID id) {
        return service.myWorkOrder(id);
    }
}
