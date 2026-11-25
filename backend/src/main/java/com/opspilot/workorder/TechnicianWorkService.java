package com.opspilot.workorder;

import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.asset.AssetDirectory;
import com.opspilot.asset.AssetRef;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.user.EmployeeDirectory;
import com.opspilot.user.EmployeeRef;
import com.opspilot.workorder.dto.Views.Ref;
import com.opspilot.workorder.dto.Views.TechnicianJob;
import com.opspilot.workorder.dto.Views.TechnicianJobSummary;

/**
 * A technician's own jobs. The technician id is ALWAYS the caller (JWT), never a parameter, and a job is visible only
 * while the caller is on it (PENDING or ACCEPTED). Anything else is 404, exactly like a job that doesn't exist.
 */
@Service
public class TechnicianWorkService {

    private final ApplicationEventPublisher events;
    private final WorkOrderRepository workOrders;
    private final CustomerDirectory customers;
    private final AssetDirectory assets;
    private final EmployeeDirectory employees;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public TechnicianWorkService(WorkOrderRepository workOrders, CustomerDirectory customers, AssetDirectory assets,
                                 EmployeeDirectory employees, CurrentUserProvider currentUserProvider, Clock clock, ApplicationEventPublisher events) {
        this.workOrders = workOrders;
        this.customers = customers;
        this.assets = assets;
        this.employees = employees;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public PageResponse<TechnicianJobSummary> myJobs(WorkOrderStatus status, Pageable requested) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Page<WorkOrder> page = workOrders.search(tenantId, null, status, me.userId(), null, -1,
                Pageables.restrict(requested, WorkOrderService.SORTABLE, WorkOrderService.DEFAULT_SORT));
        Map<UUID, CustomerRef> customerRefs = customers.findAll(tenantId,
                page.getContent().stream().map(WorkOrder::getCustomerId).distinct().toList());
        Map<UUID, AssetRef> assetRefs = assets.findAll(tenantId,
                page.getContent().stream().map(WorkOrder::getAssetId).filter(java.util.Objects::nonNull).distinct().toList());
        return PageResponse.of(page, w -> new TechnicianJobSummary(w.getId(), w.reference(),
                nameOf(customerRefs.get(w.getCustomerId())),
                w.getAssetId() == null || assetRefs.get(w.getAssetId()) == null ? null : assetRefs.get(w.getAssetId()).name(),
                w.getTitle(), w.getPriority(), w.getStatus(), w.getScheduledStart(), w.getScheduledEnd(),
                myStatus(w, me.userId())));
    }

    @Transactional(readOnly = true)
    public TechnicianJob myJob(UUID id) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        WorkOrder workOrder = visibleTo(workOrders.findByIdAndTenantId(id, tenantId), id, me.userId());
        return view(tenantId, workOrder, me.userId());
    }

    @Transactional
    public TechnicianJob accept(UUID id) {
        return change(id, (w, me) -> w.accept(me, clock.instant()));
    }

    @Transactional
    public TechnicianJob decline(UUID id, String reason) {
        return change(id, (w, me) -> w.decline(me, reason, clock.instant()));
    }

    @Transactional
    public TechnicianJob start(UUID id) {
        return change(id, (w, me) -> w.start(me, clock.instant()));
    }

    @Transactional
    public TechnicianJob complete(UUID id, String notes) {
        TechnicianJob job = change(id, (w, me) -> w.complete(me, notes, clock.instant()));
        UUID tenantId = currentUserProvider.require().requireTenantId();
        workOrders.findByIdAndTenantId(id, tenantId).ifPresent(w -> events.publishEvent(
                new WorkOrderEvents.Completed(tenantId, w.getId(), w.reference(), w.getTitle(), w.getCustomerId())));
        return job;
    }

    // ---------------- helpers ----------------

    private interface Change {
        void apply(WorkOrder workOrder, UUID technicianId);
    }

    /** Lock the row, check visibility, apply the change, return the fresh view. */
    private TechnicianJob change(UUID id, Change change) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        WorkOrder workOrder = visibleTo(workOrders.findForUpdate(id, tenantId), id, me.userId());
        change.apply(workOrder, me.userId());
        return view(tenantId, workOrders.saveAndFlush(workOrder), me.userId());
    }

    private static WorkOrder visibleTo(java.util.Optional<WorkOrder> found, UUID id, UUID technicianId) {
        return found.filter(w -> w.assignmentOf(technicianId).map(a -> a.getStatus().isOnJob()).orElse(false))
                .orElseThrow(() -> new ResourceNotFoundException("Work order", id));
    }

    private TechnicianJob view(UUID tenantId, WorkOrder w, UUID me) {
        List<UUID> teammateIds = w.assignments().stream()
                .filter(a -> a.getStatus() == AssignmentStatus.ACCEPTED && !a.getTechnicianId().equals(me))
                .map(WorkOrderAssignment::getTechnicianId).toList();
        Map<UUID, EmployeeRef> teammates = employees.findAll(tenantId, teammateIds);
        AssetRef asset = w.getAssetId() == null ? null : assets.require(tenantId, w.getAssetId());
        return new TechnicianJob(w.getId(), w.reference(), customers.contact(tenantId, w.getCustomerId()),
                WorkOrderService.assetInfo(w.getAssetId(), asset), w.getTitle(), w.getDescription(), w.getPriority(),
                w.getStatus(), w.getScheduledStart(), w.getScheduledEnd(), myStatus(w, me),
                teammateIds.stream().map(t -> new Ref(t, teammates.containsKey(t) ? teammates.get(t).fullName() : null))
                        .toList(),
                w.getStartedAt(), w.getCompletedAt(), w.getCompletionNotes());
    }

    private static AssignmentStatus myStatus(WorkOrder w, UUID me) {
        return w.assignmentOf(me).map(WorkOrderAssignment::getStatus).orElse(null);
    }

    private static String nameOf(CustomerRef customer) {
        return customer == null ? null : customer.name();
    }
}
