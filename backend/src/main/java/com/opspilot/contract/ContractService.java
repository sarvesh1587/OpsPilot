package com.opspilot.contract;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import com.opspilot.asset.AssetDirectory;
import com.opspilot.asset.AssetRef;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.persistence.TenantCounters;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.PageResponse.PageMetadata;
import com.opspilot.contract.ContractDtos.ContractSummary;
import com.opspilot.contract.ContractDtos.ContractView;
import com.opspilot.contract.ContractDtos.CreateContract;
import com.opspilot.contract.ContractDtos.Ref;
import com.opspilot.contract.ContractDtos.UpdateContract;
import com.opspilot.contract.ContractDtos.VisitView;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.user.EmployeeDirectory;
import com.opspilot.user.EmployeeRef;
import com.opspilot.workorder.WorkOrderPriority;
import com.opspilot.workorder.WorkOrderRef;
import com.opspilot.workorder.WorkOrderService;

/**
 * AMC (annual maintenance) contracts (D-079). A contract covers some of a customer's equipment from start to end
 * date with a visit every N months. A few days before each visit is due, {@link #generateDue()} (the contract worker)
 * creates the visit job, assigns the contract's technician and moves the next due date on.
 * Visit n is always due on first visit + (n-1) x interval, so dates don't drift at month ends.
 */
@Service
public class ContractService {

    private static final Logger log = LoggerFactory.getLogger(ContractService.class);
    static final String COUNTER = "contract";
    static final Set<Integer> INTERVALS = Set.of(1, 2, 3, 4, 6, 12);

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUser;
    private final CustomerDirectory customers;
    private final AssetDirectory assets;
    private final EmployeeDirectory employees;
    private final TenantCounters counters;
    private final WorkOrderService workOrders;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final int leadDays;

    public ContractService(JdbcTemplate jdbc, CurrentUserProvider currentUser, CustomerDirectory customers,
                           AssetDirectory assets, EmployeeDirectory employees, TenantCounters counters,
                           WorkOrderService workOrders, PlatformTransactionManager txManager, Clock clock,
                           @Value("${opspilot.contracts.lead-days:7}") int leadDays) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.customers = customers;
        this.assets = assets;
        this.employees = employees;
        this.counters = counters;
        this.workOrders = workOrders;
        this.tx = new TransactionTemplate(txManager);
        this.clock = clock;
        this.leadDays = leadDays;
    }

    // ------------------------------------------------------------------ office

    @Transactional(readOnly = true)
    public PageResponse<ContractSummary> list(String status, UUID customerId, int page, int size) {
        return summaries(currentUser.require().requireTenantId(), status, customerId, page, size);
    }

    @Transactional(readOnly = true)
    public ContractView get(UUID id) {
        UUID tenantId = currentUser.require().requireTenantId();
        return view(tenantId, row(tenantId, id, false));
    }

    @Transactional
    public ContractView create(CreateContract body) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        CustomerRef customer = customers.require(tenantId, body.customerId());
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer '" + customer.name() + "' is inactive");
        }
        if (!INTERVALS.contains(body.intervalMonths())) {
            throw new InvalidRequestException("A visit can be every 1, 2, 3, 4, 6 or 12 months.");
        }
        if (!body.endDate().isAfter(body.startDate())) {
            throw new InvalidRequestException("The end date must be after the start date.");
        }
        LocalDate first = body.firstVisitDate() == null ? body.startDate() : body.firstVisitDate();
        if (first.isBefore(body.startDate()) || first.isAfter(body.endDate())) {
            throw new InvalidRequestException("The first visit must be between the start and end date.");
        }
        if (first.isBefore(today(tenantId))) {
            throw new InvalidRequestException("The first visit can't be in the past.");
        }
        checkTechnician(tenantId, body.technicianId());
        List<UUID> assetIds = checkAssets(tenantId, body.customerId(), body.assetIds());
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO service_contracts (id, tenant_id, number, customer_id, title, notes, start_date, end_date,
                    interval_months, first_visit_date, next_visit_date, technician_id, contract_value, currency, status,
                    created_at, updated_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?, ?)""",
                id, tenantId, counters.next(tenantId, COUNTER), body.customerId(), body.title().trim(),
                blankToNull(body.notes()), body.startDate(), body.endDate(), body.intervalMonths(), first, first,
                body.technicianId(), body.contractValue(), body.currency(), now, now, me.userId());
        writeAssets(tenantId, id, assetIds);
        return view(tenantId, row(tenantId, id, false));
    }

    @Transactional
    public ContractView update(UUID id, UpdateContract body) {
        UUID tenantId = currentUser.require().requireTenantId();
        Row r = row(tenantId, id, true);
        checkVersion(r, body.version());
        if (!r.status().equals("ACTIVE")) {
            throw new BusinessRuleViolationException("Only an active contract can be changed.");
        }
        checkTechnician(tenantId, body.technicianId());
        List<UUID> assetIds = checkAssets(tenantId, r.customerId(), body.assetIds());
        jdbc.update("""
                UPDATE service_contracts SET title = ?, notes = ?, technician_id = ?, contract_value = ?, updated_at = ?,
                       version = version + 1
                WHERE tenant_id = ? AND id = ?""",
                body.title().trim(), blankToNull(body.notes()), body.technicianId(), body.contractValue(),
                Timestamp.from(clock.instant()), tenantId, id);
        jdbc.update("DELETE FROM service_contract_assets WHERE tenant_id = ? AND contract_id = ?", tenantId, id);
        writeAssets(tenantId, id, assetIds);
        return view(tenantId, row(tenantId, id, false));
    }

    /** Stops future visits. Jobs already created stay; the office cancels them on their own if needed. */
    @Transactional
    public ContractView cancel(UUID id, long version, String reason) {
        UUID tenantId = currentUser.require().requireTenantId();
        Row r = row(tenantId, id, true);
        checkVersion(r, version);
        if (!r.status().equals("ACTIVE")) {
            throw new BusinessRuleViolationException("This contract is not active.");
        }
        jdbc.update("""
                UPDATE service_contracts SET status = 'CANCELLED', cancel_reason = ?, next_visit_date = NULL,
                       updated_at = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?""", reason.trim(), Timestamp.from(clock.instant()), tenantId, id);
        return view(tenantId, row(tenantId, id, false));
    }

    /** "Create the next visit now", without waiting for the worker's lead time. */
    @Transactional
    public ContractView createNextVisit(UUID id, long version) {
        UUID tenantId = currentUser.require().requireTenantId();
        Row r = row(tenantId, id, true);
        checkVersion(r, version);
        if (!r.status().equals("ACTIVE") || r.nextVisitDate() == null) {
            throw new BusinessRuleViolationException("This contract has no visit left to create.");
        }
        createVisit(tenantId, r);
        return view(tenantId, row(tenantId, id, false));
    }

    // ------------------------------------------------------------------ portal (customer login)

    @Transactional(readOnly = true)
    public PageResponse<ContractSummary> listMine(int page, int size) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        return summaries(tenantId, null, myCustomer(tenantId, me), page, size);
    }

    @Transactional(readOnly = true)
    public ContractView getMine(UUID id) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        Row r = row(tenantId, id, false);
        if (!r.customerId().equals(myCustomer(tenantId, me))) {
            throw new ResourceNotFoundException("Contract", id);
        }
        return view(tenantId, r);
    }

    // ------------------------------------------------------------------ the worker

    /**
     * Runs without a user, for every organization: ends contracts past their end date, then creates the visit job
     * for each active contract whose next visit is due within the lead time (in that organization's own date).
     * Each contract is its own transaction and is locked with SKIP LOCKED, so two app instances never create the
     * same visit (and uq_contract_visits_due would refuse it anyway). Returns the number of jobs created.
     */
    public int generateDue() {
        Timestamp now = Timestamp.from(clock.instant());
        tx.executeWithoutResult(s -> jdbc.update("""
                UPDATE service_contracts c SET status = 'ENDED', next_visit_date = NULL, updated_at = ?, version = c.version + 1
                FROM tenants t
                WHERE t.id = c.tenant_id AND c.status = 'ACTIVE'
                  AND c.end_date < (CAST(? AS timestamptz) AT TIME ZONE t.time_zone)::date""", now, now));
        List<UUID[]> due = jdbc.query("""
                SELECT c.tenant_id, c.id FROM service_contracts c JOIN tenants t ON t.id = c.tenant_id
                WHERE c.status = 'ACTIVE' AND c.next_visit_date IS NOT NULL
                  AND c.next_visit_date <= (CAST(? AS timestamptz) AT TIME ZONE t.time_zone)::date + ?
                ORDER BY c.next_visit_date""",
                (rs, n) -> new UUID[] {rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)}, now, leadDays);
        int created = 0;
        for (UUID[] d : due) {
            try {
                Boolean made = tx.execute(s -> {
                    List<Row> locked = jdbc.query(SELECT + " FOR UPDATE SKIP LOCKED", ContractService::mapRow, d[0], d[1]);
                    if (locked.isEmpty()) {
                        return false;
                    }
                    Row r = locked.get(0);
                    if (!r.status().equals("ACTIVE") || r.nextVisitDate() == null
                            || r.nextVisitDate().isAfter(today(d[0]).plusDays(leadDays))) {
                        return false; // another worker got there first
                    }
                    createVisit(d[0], r);
                    return true;
                });
                if (Boolean.TRUE.equals(made)) {
                    created++;
                }
            } catch (RuntimeException e) {
                // e.g. the customer was made inactive: leave the contract as it is, try again next run
                log.warn("Contract {} visit not created: {}", d[1], e.getMessage());
            }
        }
        return created;
    }

    private void createVisit(UUID tenantId, Row r) {
        Integer done = jdbc.queryForObject("SELECT count(*) FROM service_contract_visits WHERE tenant_id = ? AND contract_id = ?",
                Integer.class, tenantId, r.id());
        int visitNumber = (done == null ? 0 : done) + 1;
        LocalDate dueDate = r.nextVisitDate();
        List<Ref> covered = contractAssets(tenantId, r.id());
        StringBuilder description = new StringBuilder("Maintenance visit ").append(visitNumber).append(" under ")
                .append(reference(r.number())).append(", due ").append(dueDate).append('.');
        if (!covered.isEmpty()) {
            description.append("\nEquipment: ").append(String.join(", ", covered.stream().map(Ref::name).toList())).append('.');
        }
        if (r.notes() != null) {
            description.append("\n\n").append(r.notes());
        }
        List<UUID> technicians = r.technicianId() != null && isActiveTechnician(tenantId, r.technicianId())
                ? List.of(r.technicianId()) : List.of();
        String title = "AMC visit " + visitNumber + ": " + r.title();
        WorkOrderRef job = workOrders.createFor(tenantId, r.customerId(), covered.size() == 1 ? covered.get(0).id() : null,
                title.length() > 150 ? title.substring(0, 150) : title,
                description.length() > 4000 ? description.substring(0, 4000) : description.toString(),
                WorkOrderPriority.MEDIUM, technicians, r.createdBy());
        jdbc.update("""
                INSERT INTO service_contract_visits (id, tenant_id, contract_id, visit_number, due_date, work_order_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""",
                UUID.randomUUID(), tenantId, r.id(), visitNumber, dueDate, job.id(), Timestamp.from(clock.instant()));
        LocalDate next = r.firstVisitDate().plusMonths((long) r.intervalMonths() * visitNumber);
        jdbc.update("UPDATE service_contracts SET next_visit_date = ?, updated_at = ?, version = version + 1 WHERE tenant_id = ? AND id = ?",
                next.isAfter(r.endDate()) ? null : next, Timestamp.from(clock.instant()), tenantId, r.id());
    }

    // ------------------------------------------------------------------ helpers

    record Row(UUID id, long number, UUID customerId, String title, String notes, LocalDate startDate, LocalDate endDate,
               int intervalMonths, LocalDate firstVisitDate, LocalDate nextVisitDate, UUID technicianId,
               BigDecimal contractValue, String currency, String status, String cancelReason, java.time.Instant createdAt,
               UUID createdBy, long version) {
    }

    private static final String SELECT = """
            SELECT id, number, customer_id, title, notes, start_date, end_date, interval_months, first_visit_date,
                   next_visit_date, technician_id, contract_value, currency, status, cancel_reason, created_at,
                   created_by, version
            FROM service_contracts WHERE tenant_id = ? AND id = ?""";

    private static Row mapRow(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getLong(2), rs.getObject(3, UUID.class), rs.getString(4),
                rs.getString(5), rs.getObject(6, LocalDate.class), rs.getObject(7, LocalDate.class), rs.getInt(8),
                rs.getObject(9, LocalDate.class), rs.getObject(10, LocalDate.class), rs.getObject(11, UUID.class),
                rs.getBigDecimal(12), rs.getString(13), rs.getString(14), rs.getString(15),
                rs.getTimestamp(16).toInstant(), rs.getObject(17, UUID.class), rs.getLong(18));
    }

    private Row row(UUID tenantId, UUID id, boolean forUpdate) {
        List<Row> rows = jdbc.query(forUpdate ? SELECT + " FOR UPDATE" : SELECT, ContractService::mapRow, tenantId, id);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Contract", id);
        }
        return rows.get(0);
    }

    private ContractView view(UUID tenantId, Row r) {
        CustomerRef customer = customers.require(tenantId, r.customerId());
        Ref technician = null;
        if (r.technicianId() != null) {
            EmployeeRef e = employees.findAll(tenantId, List.of(r.technicianId())).get(r.technicianId());
            technician = e == null ? null : new Ref(e.id(), e.fullName());
        }
        List<VisitView> visits = jdbc.query("""
                SELECT v.visit_number, v.due_date, w.id, w.work_order_number, w.status
                FROM service_contract_visits v
                JOIN work_orders w ON w.tenant_id = v.tenant_id AND w.id = v.work_order_id
                WHERE v.tenant_id = ? AND v.contract_id = ? ORDER BY v.visit_number""",
                (rs, n) -> new VisitView(rs.getInt(1), rs.getObject(2, LocalDate.class),
                        new Ref(rs.getObject(3, UUID.class), "WO-%06d".formatted(rs.getLong(4))), rs.getString(5)),
                tenantId, r.id());
        return new ContractView(r.id(), reference(r.number()), new Ref(customer.id(), customer.name()), r.title(),
                r.notes(), r.startDate(), r.endDate(), r.intervalMonths(), r.firstVisitDate(), r.nextVisitDate(),
                technician, r.contractValue(), r.currency(), r.status(), r.cancelReason(),
                contractAssets(tenantId, r.id()), visits, r.createdAt(), r.version());
    }

    private List<Ref> contractAssets(UUID tenantId, UUID contractId) {
        return jdbc.query("""
                SELECT a.id, a.name FROM service_contract_assets ca
                JOIN assets a ON a.tenant_id = ca.tenant_id AND a.id = ca.asset_id
                WHERE ca.tenant_id = ? AND ca.contract_id = ? ORDER BY a.name""",
                (rs, n) -> new Ref(rs.getObject(1, UUID.class), rs.getString(2)), tenantId, contractId);
    }

    private PageResponse<ContractSummary> summaries(UUID tenantId, String status, UUID customerId, int page, int size) {
        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNumber = Math.max(page, 0);
        StringBuilder where = new StringBuilder(" WHERE c.tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (status != null && !status.isBlank()) {
            where.append(" AND c.status = ?");
            args.add(status);
        }
        if (customerId != null) {
            where.append(" AND c.customer_id = ?");
            args.add(customerId);
        }
        String from = " FROM service_contracts c JOIN customers cu ON cu.tenant_id = c.tenant_id AND cu.id = c.customer_id";
        Long total = jdbc.queryForObject("SELECT count(*)" + from + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(pageSize);
        pageArgs.add((long) pageNumber * pageSize);
        List<ContractSummary> content = jdbc.query("""
                SELECT c.id, c.number, cu.id, cu.name, c.title, c.status, c.interval_months, c.next_visit_date, c.end_date,
                       (SELECT count(*) FROM service_contract_visits v WHERE v.tenant_id = c.tenant_id AND v.contract_id = c.id)"""
                + from + where + " ORDER BY c.status, c.next_visit_date NULLS LAST, c.created_at DESC LIMIT ? OFFSET ?",
                (rs, n) -> new ContractSummary(rs.getObject(1, UUID.class), reference(rs.getLong(2)),
                        new Ref(rs.getObject(3, UUID.class), rs.getString(4)), rs.getString(5), rs.getString(6),
                        rs.getInt(7), rs.getObject(8, LocalDate.class), rs.getObject(9, LocalDate.class), rs.getInt(10)),
                pageArgs.toArray());
        long count = total == null ? 0 : total;
        return new PageResponse<>(content, new PageMetadata(pageNumber, pageSize, count, (int) ((count + pageSize - 1) / pageSize)));
    }

    private void checkTechnician(UUID tenantId, UUID technicianId) {
        if (technicianId == null) {
            return;
        }
        EmployeeRef e = employees.findAll(tenantId, List.of(technicianId)).get(technicianId);
        if (e == null) {
            throw new ResourceNotFoundException("Technician", technicianId);
        }
        if (!e.isActiveTechnician()) {
            throw new BusinessRuleViolationException(e.fullName() + " is not an active technician");
        }
    }

    private boolean isActiveTechnician(UUID tenantId, UUID technicianId) {
        EmployeeRef e = employees.findAll(tenantId, List.of(technicianId)).get(technicianId);
        return e != null && e.isActiveTechnician();
    }

    private List<UUID> checkAssets(UUID tenantId, UUID customerId, List<UUID> assetIds) {
        if (assetIds == null || assetIds.isEmpty()) {
            return List.of();
        }
        List<UUID> distinct = assetIds.stream().distinct().toList();
        Map<UUID, AssetRef> found = assets.findAll(tenantId, distinct);
        for (UUID assetId : distinct) {
            AssetRef a = found.get(assetId);
            if (a == null || !a.customerId().equals(customerId)) {
                throw new ResourceNotFoundException("Asset", assetId);
            }
            if (!a.isActive()) {
                throw new BusinessRuleViolationException("Asset '" + a.name() + "' is retired");
            }
        }
        return distinct;
    }

    private void writeAssets(UUID tenantId, UUID contractId, List<UUID> assetIds) {
        for (UUID assetId : assetIds) {
            jdbc.update("INSERT INTO service_contract_assets (tenant_id, contract_id, asset_id) VALUES (?, ?, ?)",
                    tenantId, contractId, assetId);
        }
    }

    private UUID myCustomer(UUID tenantId, CurrentUser me) {
        return customers.customerIdOfLogin(tenantId, me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", me.userId()));
    }

    private static void checkVersion(Row r, Long version) {
        if (!Objects.equals(r.version(), version)) {
            throw new ConflictException("This contract was modified by someone else. Reload and try again.");
        }
    }

    private LocalDate today(UUID tenantId) {
        String zone = jdbc.queryForObject("SELECT time_zone FROM tenants WHERE id = ?", String.class, tenantId);
        return LocalDate.now(clock.withZone(ZoneId.of(zone)));
    }

    static String reference(long number) {
        return "AMC-%06d".formatted(number);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
