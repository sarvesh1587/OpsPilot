package com.opspilot.workorder;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.user.EmployeeDirectory;
import com.opspilot.user.EmployeeRef;
import com.opspilot.workorder.dto.Views.CalendarEntry;
import com.opspilot.workorder.dto.Views.Ref;
import com.opspilot.workorder.dto.Views.WorkOrderResponse;

/** When jobs happen (D-034). The no-double-booking rule is guarded here and enforced by the database. */
@Service
public class ScheduleService {

    static final Duration MAX_VISIT = Duration.ofDays(7);
    static final Duration MAX_CALENDAR_RANGE = Duration.ofDays(31);

    private final ApplicationEventPublisher events;
    private final WorkOrderRepository workOrders;
    private final WorkOrderService workOrderService;
    private final AssignmentRepository assignments;
    private final SchedulingGuard guard;
    private final CustomerDirectory customers;
    private final EmployeeDirectory employees;
    private final CurrentUserProvider currentUserProvider;

    public ScheduleService(WorkOrderRepository workOrders, WorkOrderService workOrderService,
                           AssignmentRepository assignments, SchedulingGuard guard, CustomerDirectory customers,
                           EmployeeDirectory employees, CurrentUserProvider currentUserProvider, ApplicationEventPublisher events) {
        this.workOrders = workOrders;
        this.workOrderService = workOrderService;
        this.assignments = assignments;
        this.guard = guard;
        this.customers = customers;
        this.employees = employees;
        this.currentUserProvider = currentUserProvider;
        this.events = events;
    }

    @Transactional
    public WorkOrderResponse schedule(UUID workOrderId, Instant start, Instant end, long version) {
        requireWindow(start, end, MAX_VISIT, "A visit");
        UUID tenantId = tenantId();
        WorkOrder workOrder = workOrderService.lock(tenantId, workOrderId);
        WorkOrderService.checkVersion(workOrder, version);
        workOrder.schedule(start, end);
        guard.requireTechniciansFree(workOrder);
        WorkOrder saved = workOrders.saveAndFlush(workOrder);
        List<UUID> onJob = saved.assignments().stream().filter(a -> a.getStatus().isOnJob())
                .map(WorkOrderAssignment::getTechnicianId).toList();
        if (!onJob.isEmpty()) {
            events.publishEvent(new WorkOrderEvents.Scheduled(tenantId, saved.getId(), saved.reference(),
                    saved.getTitle(), saved.getScheduledStart(), saved.getScheduledEnd(), onJob));
        }
        return workOrderService.view(tenantId, saved);
    }

    @Transactional
    public WorkOrderResponse unschedule(UUID workOrderId, long version) {
        UUID tenantId = tenantId();
        WorkOrder workOrder = workOrderService.lock(tenantId, workOrderId);
        WorkOrderService.checkVersion(workOrder, version);
        workOrder.unschedule();
        return workOrderService.view(tenantId, workOrders.saveAndFlush(workOrder));
    }

    /** Staff calendar for the organization, optionally for one technician. */
    @Transactional(readOnly = true)
    public List<CalendarEntry> calendar(Instant from, Instant to, UUID technicianId) {
        requireWindow(from, to, MAX_CALENDAR_RANGE, "The calendar range");
        UUID tenantId = tenantId();
        return entries(tenantId, workOrders.calendar(tenantId, from, to, technicianId));
    }

    /** A technician's own calendar. */
    @Transactional(readOnly = true)
    public List<CalendarEntry> myCalendar(Instant from, Instant to) {
        requireWindow(from, to, MAX_CALENDAR_RANGE, "The calendar range");
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        return entries(tenantId, workOrders.calendar(tenantId, from, to, me.userId()));
    }

    /** Active technicians with nothing booked in [start, end). */
    @Transactional(readOnly = true)
    public List<Ref> availableTechnicians(Instant start, Instant end) {
        requireWindow(start, end, MAX_VISIT, "A visit");
        UUID tenantId = tenantId();
        Set<UUID> busy = new HashSet<>(assignments.busyTechnicians(tenantId, start, end));
        return employees.activeTechnicians(tenantId).stream()
                .filter(t -> !busy.contains(t.id()))
                .map(t -> new Ref(t.id(), t.fullName()))
                .toList();
    }

    // ---------------- helpers ----------------

    private List<CalendarEntry> entries(UUID tenantId, List<WorkOrder> jobs) {
        Map<UUID, CustomerRef> customerRefs = customers.findAll(tenantId,
                jobs.stream().map(WorkOrder::getCustomerId).distinct().toList());
        Map<UUID, EmployeeRef> technicianRefs = employees.findAll(tenantId, jobs.stream()
                .flatMap(w -> w.assignments().stream()).map(WorkOrderAssignment::getTechnicianId).distinct().toList());
        return jobs.stream().map(w -> new CalendarEntry(w.getId(), w.reference(), w.getTitle(), w.getPriority(),
                w.getStatus(),
                new Ref(w.getCustomerId(), customerRefs.containsKey(w.getCustomerId())
                        ? customerRefs.get(w.getCustomerId()).name() : null),
                w.getScheduledStart(), w.getScheduledEnd(),
                w.assignments().stream().filter(a -> a.getStatus().isOnJob())
                        .map(a -> new Ref(a.getTechnicianId(), technicianRefs.containsKey(a.getTechnicianId())
                                ? technicianRefs.get(a.getTechnicianId()).fullName() : null))
                        .toList()))
                .toList();
    }

    private static void requireWindow(Instant start, Instant end, Duration max, String what) {
        if (start == null || end == null || !end.isAfter(start)) {
            throw new InvalidRequestException(what + " must end after it starts");
        }
        if (Duration.between(start, end).compareTo(max) > 0) {
            throw new InvalidRequestException(what + " can be at most " + max.toDays() + " days");
        }
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }
}
