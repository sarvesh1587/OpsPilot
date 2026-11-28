package com.opspilot.workorder;

import java.time.Clock;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.asset.AssetDirectory;
import com.opspilot.asset.AssetRef;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.persistence.TenantCounters;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.LikePatterns;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.common.web.References;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.servicerequest.ApprovedRequest;
import com.opspilot.servicerequest.ServiceRequestDirectory;
import com.opspilot.user.EmployeeDirectory;
import com.opspilot.user.EmployeeRef;
import com.opspilot.workorder.dto.CreateWorkOrderRequest;
import com.opspilot.workorder.dto.UpdateWorkOrderRequest;
import com.opspilot.workorder.dto.Views.AssetInfo;
import com.opspilot.workorder.dto.Views.AssignmentView;
import com.opspilot.workorder.dto.Views.Ref;
import com.opspilot.workorder.dto.Views.WorkOrderResponse;

/** Staff side of work orders (ADMIN, MANAGER). Every reference is checked inside the caller's organization. */
@Service
public class WorkOrderService {

    static final String COUNTER = "work_order";
    static final Set<String> SORTABLE = Set.of("createdAt", "priority", "status", "workOrderNumber");
    static final Sort DEFAULT_SORT = Sort.by(Sort.Direction.DESC, "createdAt");

    private final ApplicationEventPublisher events;
    private final WorkOrderRepository workOrders;
    private final CustomerDirectory customers;
    private final AssetDirectory assets;
    private final ServiceRequestDirectory serviceRequests;
    private final EmployeeDirectory employees;
    private final TenantCounters counters;
    private final SchedulingGuard schedulingGuard;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public WorkOrderService(WorkOrderRepository workOrders, CustomerDirectory customers, AssetDirectory assets,
                            ServiceRequestDirectory serviceRequests, EmployeeDirectory employees,
                            TenantCounters counters, SchedulingGuard schedulingGuard,
                            CurrentUserProvider currentUserProvider, Clock clock, ApplicationEventPublisher events) {
        this.workOrders = workOrders;
        this.customers = customers;
        this.assets = assets;
        this.serviceRequests = serviceRequests;
        this.employees = employees;
        this.counters = counters;
        this.schedulingGuard = schedulingGuard;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.events = events;
    }

    @Transactional
    public WorkOrderResponse createPlanned(CreateWorkOrderRequest body) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        requireActiveCustomer(tenantId, body.customerId());
        if (body.assetId() != null) {
            AssetRef asset = assets.require(tenantId, body.assetId());
            if (!asset.customerId().equals(body.customerId())) {
                throw new ResourceNotFoundException("Asset", body.assetId());
            }
            if (!asset.isActive()) {
                throw new BusinessRuleViolationException("Asset '" + asset.name() + "' is retired");
            }
        }
        WorkOrder workOrder = WorkOrder.open(tenantId, counters.next(tenantId, COUNTER), null, body.customerId(),
                body.assetId(), body.title(), body.description(), body.priority());
        List<UUID> assigned = assignAll(tenantId, workOrder, body.technicianIds(), caller.userId());
        return view(tenantId, announceAssigned(workOrders.saveAndFlush(workOrder), assigned));
    }

    /**
     * For other modules (an approved quote, a due AMC visit, D-079): a job in the given organization, assigned by
     * {@code by}. Customer, equipment and technicians go through the same checks as a job typed in by the office.
     */
    @Transactional
    public WorkOrderRef createFor(UUID tenantId, UUID customerId, UUID assetId, String title, String description,
                                  WorkOrderPriority priority, List<UUID> technicianIds, UUID by) {
        requireActiveCustomer(tenantId, customerId);
        if (assetId != null) {
            AssetRef asset = assets.require(tenantId, assetId);
            if (!asset.customerId().equals(customerId) || !asset.isActive()) {
                assetId = null; // equipment moved or retired since: the job still happens, without the link
            }
        }
        WorkOrder workOrder = WorkOrder.open(tenantId, counters.next(tenantId, COUNTER), null, customerId, assetId,
                title, description, priority);
        List<UUID> assigned = assignAll(tenantId, workOrder, technicianIds, by);
        WorkOrder saved = announceAssigned(workOrders.saveAndFlush(workOrder), assigned);
        return new WorkOrderRef(saved.getId(), saved.reference(), customerId, saved.getStatus());
    }

    /** One work order per request: checked here for a clear 409, and by uq_work_orders_service_request in the DB. */
    @Transactional
    public WorkOrderResponse createFromServiceRequest(UUID serviceRequestId, List<UUID> technicianIds) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        ApprovedRequest request = serviceRequests.requireApproved(tenantId, serviceRequestId);
        if (workOrders.existsByTenantIdAndServiceRequestId(tenantId, serviceRequestId)) {
            throw new ConflictException(request.reference() + " already has a work order");
        }
        requireActiveCustomer(tenantId, request.customerId());
        WorkOrder workOrder = WorkOrder.open(tenantId, counters.next(tenantId, COUNTER), request.id(),
                request.customerId(), request.assetId(), request.title(), request.description(),
                WorkOrderPriority.valueOf(request.priority()));
        List<UUID> assigned = assignAll(tenantId, workOrder, technicianIds, caller.userId());
        return view(tenantId, announceAssigned(workOrders.saveAndFlush(workOrder), assigned));
    }

    @Transactional(readOnly = true)
    public PageResponse<WorkOrderResponse> list(UUID customerId, WorkOrderStatus status, UUID technicianId, String q,
                                                Pageable requested) {
        UUID tenantId = tenantId();
        Page<WorkOrder> page = workOrders.search(tenantId, customerId, status, technicianId, LikePatterns.contains(q),
                References.number(q, "WO"), Pageables.restrict(requested, SORTABLE, DEFAULT_SORT));
        Lookups lookups = lookups(tenantId, page.getContent());
        return PageResponse.of(page, w -> view(w, lookups));
    }

    @Transactional(readOnly = true)
    public WorkOrderResponse get(UUID id) {
        UUID tenantId = tenantId();
        return view(tenantId, load(tenantId, id));
    }

    @Transactional
    public WorkOrderResponse update(UUID id, UpdateWorkOrderRequest body) {
        UUID tenantId = tenantId();
        WorkOrder workOrder = lock(tenantId, id);
        checkVersion(workOrder, body.version());
        workOrder.edit(body.title(), body.description(), body.priority());
        return view(tenantId, workOrders.saveAndFlush(workOrder));
    }

    @Transactional
    public WorkOrderResponse assign(UUID id, List<UUID> technicianIds) {
        CurrentUser caller = currentUserProvider.require();
        UUID tenantId = caller.requireTenantId();
        WorkOrder workOrder = lock(tenantId, id);
        List<UUID> assigned = assignAll(tenantId, workOrder, technicianIds, caller.userId());
        schedulingGuard.requireTechniciansFree(workOrder); // a scheduled job blocks the new technicians' time too
        return view(tenantId, announceAssigned(workOrders.saveAndFlush(workOrder), assigned));
    }

    @Transactional
    public WorkOrderResponse unassign(UUID id, UUID technicianId) {
        UUID tenantId = tenantId();
        WorkOrder workOrder = lock(tenantId, id);
        workOrder.unassign(technicianId);
        return view(tenantId, workOrders.saveAndFlush(workOrder));
    }

    @Transactional
    public WorkOrderResponse cancel(UUID id, long version, String reason) {
        UUID tenantId = tenantId();
        WorkOrder workOrder = lock(tenantId, id);
        checkVersion(workOrder, version);
        workOrder.cancel(reason);
        return view(tenantId, workOrders.saveAndFlush(workOrder));
    }

    // ---------------- helpers ----------------

    /**
     * Every id must be an ACTIVE TECHNICIAN of this organization. Unknown or other-organization ids are 404 (we don't
     * reveal which ids exist elsewhere); a known employee who isn't an active technician is 422.
     */
    private List<UUID> assignAll(UUID tenantId, WorkOrder workOrder, Collection<UUID> technicianIds, UUID by) {
        if (technicianIds == null || technicianIds.isEmpty()) {
            return List.of();
        }
        List<UUID> distinct = technicianIds.stream().distinct().toList();
        Map<UUID, EmployeeRef> found = employees.findAll(tenantId, distinct);
        for (UUID technicianId : distinct) {
            EmployeeRef employee = found.get(technicianId);
            if (employee == null) {
                throw new ResourceNotFoundException("Technician", technicianId);
            }
            if (!employee.isActiveTechnician()) {
                throw new BusinessRuleViolationException(employee.fullName() + " is not an active technician");
            }
            workOrder.assign(technicianId, by, clock.instant());
        }
        return distinct;
    }

    /** After the save (ids exist, constraints passed) and still inside the transaction. */
    private WorkOrder announceAssigned(WorkOrder saved, List<UUID> technicianIds) {
        if (!technicianIds.isEmpty()) {
            events.publishEvent(new WorkOrderEvents.TechniciansAssigned(saved.getTenantId(), saved.getId(),
                    saved.reference(), saved.getTitle(), technicianIds));
        }
        return saved;
    }

    private void requireActiveCustomer(UUID tenantId, UUID customerId) {
        CustomerRef customer = customers.require(tenantId, customerId);
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer '" + customer.name() + "' is inactive");
        }
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }

    private WorkOrder load(UUID tenantId, UUID id) {
        return workOrders.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Work order", id));
    }

    WorkOrder lock(UUID tenantId, UUID id) {
        return workOrders.findForUpdate(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Work order", id));
    }

    static void checkVersion(WorkOrder workOrder, long expected) {
        if (!Objects.equals(workOrder.getVersion(), expected)) {
            throw new ConflictException("This work order was modified by someone else. Reload and try again.");
        }
    }

    // ---------------- views (one query per lookup type for a whole page: no N+1) ----------------

    record Lookups(Map<UUID, CustomerRef> customers, Map<UUID, AssetRef> assets, Map<UUID, String> requests,
                   Map<UUID, EmployeeRef> technicians) {
    }

    Lookups lookups(UUID tenantId, List<WorkOrder> page) {
        List<UUID> customerIds = page.stream().map(WorkOrder::getCustomerId).distinct().toList();
        List<UUID> assetIds = page.stream().map(WorkOrder::getAssetId).filter(Objects::nonNull).distinct().toList();
        List<UUID> requestIds = page.stream().map(WorkOrder::getServiceRequestId).filter(Objects::nonNull)
                .distinct().toList();
        List<UUID> technicianIds = page.stream().flatMap(w -> w.assignments().stream())
                .map(WorkOrderAssignment::getTechnicianId).distinct().toList();
        return new Lookups(customers.findAll(tenantId, customerIds), assets.findAll(tenantId, assetIds),
                serviceRequests.references(tenantId, requestIds), employees.findAll(tenantId, technicianIds));
    }

    WorkOrderResponse view(UUID tenantId, WorkOrder workOrder) {
        return view(workOrder, lookups(tenantId, List.of(workOrder)));
    }

    static WorkOrderResponse view(WorkOrder w, Lookups l) {
        CustomerRef customer = l.customers().get(w.getCustomerId());
        List<AssignmentView> assignments = new ArrayList<>();
        for (WorkOrderAssignment a : w.assignments()) {
            EmployeeRef technician = l.technicians().get(a.getTechnicianId());
            assignments.add(new AssignmentView(new Ref(a.getTechnicianId(), technician == null ? null : technician.fullName()),
                    a.getStatus(), a.getDeclineReason(), a.getAssignedAt(), a.getRespondedAt()));
        }
        return new WorkOrderResponse(w.getId(), w.reference(),
                w.getServiceRequestId() == null ? null
                        : new Ref(w.getServiceRequestId(), l.requests().get(w.getServiceRequestId())),
                new Ref(w.getCustomerId(), customer == null ? null : customer.name()),
                assetInfo(w.getAssetId(), w.getAssetId() == null ? null : l.assets().get(w.getAssetId())),
                w.getTitle(), w.getDescription(), w.getPriority(), w.getStatus(), w.getScheduledStart(),
                w.getScheduledEnd(), assignments, w.getStartedAt(),
                w.getCompletedAt(), w.getCompletionNotes(), w.getCancellationReason(), w.getCreatedAt(),
                w.getUpdatedAt(), w.getVersion());
    }

    static AssetInfo assetInfo(UUID assetId, AssetRef asset) {
        if (assetId == null) {
            return null;
        }
        return asset == null ? new AssetInfo(assetId, null, null, null, null)
                : new AssetInfo(asset.id(), asset.name(), asset.model(), asset.serialNumber(), asset.location());
    }
}
