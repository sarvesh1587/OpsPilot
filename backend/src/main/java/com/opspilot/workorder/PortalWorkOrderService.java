package com.opspilot.workorder;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.workorder.WorkOrderService.Lookups;
import com.opspilot.workorder.dto.Views.PortalWorkOrder;
import com.opspilot.workorder.dto.Views.Ref;

/** Customers follow the progress of their own work orders. Technicians' names only for those who accepted. */
@Service
public class PortalWorkOrderService {

    private final WorkOrderRepository workOrders;
    private final WorkOrderService workOrderService;
    private final CustomerDirectory customers;
    private final CurrentUserProvider currentUserProvider;

    public PortalWorkOrderService(WorkOrderRepository workOrders, WorkOrderService workOrderService,
                                  CustomerDirectory customers, CurrentUserProvider currentUserProvider) {
        this.workOrders = workOrders;
        this.workOrderService = workOrderService;
        this.customers = customers;
        this.currentUserProvider = currentUserProvider;
    }

    @Transactional(readOnly = true)
    public PageResponse<PortalWorkOrder> myWorkOrders(WorkOrderStatus status, Pageable requested) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        UUID customerId = myCustomer(tenantId, me);
        Page<WorkOrder> page = workOrders.search(tenantId, customerId, status, null, null, -1,
                Pageables.restrict(requested, WorkOrderService.SORTABLE, WorkOrderService.DEFAULT_SORT));
        Lookups lookups = workOrderService.lookups(tenantId, page.getContent());
        return PageResponse.of(page, w -> view(w, lookups));
    }

    @Transactional(readOnly = true)
    public PortalWorkOrder myWorkOrder(UUID id) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        WorkOrder w = workOrders.findByIdAndTenantIdAndCustomerId(id, tenantId, myCustomer(tenantId, me))
                .orElseThrow(() -> new ResourceNotFoundException("Work order", id));
        return view(w, workOrderService.lookups(tenantId, List.of(w)));
    }

    private UUID myCustomer(UUID tenantId, CurrentUser me) {
        return customers.customerIdOfLogin(tenantId, me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", me.userId()));
    }

    private static PortalWorkOrder view(WorkOrder w, Lookups l) {
        List<String> technicians = w.assignments().stream()
                .filter(a -> a.getStatus() == AssignmentStatus.ACCEPTED)
                .map(a -> l.technicians().get(a.getTechnicianId()))
                .filter(Objects::nonNull)
                .map(t -> t.fullName())
                .toList();
        Map<UUID, com.opspilot.asset.AssetRef> assets = l.assets();
        Ref asset = w.getAssetId() == null ? null
                : new Ref(w.getAssetId(), assets.get(w.getAssetId()) == null ? null : assets.get(w.getAssetId()).name());
        return new PortalWorkOrder(w.getId(), w.reference(),
                w.getServiceRequestId() == null ? null : l.requests().get(w.getServiceRequestId()), asset, w.getTitle(),
                w.getStatus(), w.getScheduledStart(), w.getScheduledEnd(), technicians, w.getStartedAt(), w.getCompletedAt(), w.getCompletionNotes(),
                w.getCreatedAt());
    }
}
