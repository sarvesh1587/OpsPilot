package com.opspilot.reporting;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.reporting.ReportViews.Aging;
import com.opspilot.reporting.ReportViews.CurrencyRevenue;
import com.opspilot.reporting.ReportViews.Month;
import com.opspilot.reporting.ReportViews.PartUsage;
import com.opspilot.reporting.ReportViews.Period;
import com.opspilot.reporting.ReportViews.TechnicianRow;
import com.opspilot.reporting.ReportViews.WarehouseValue;

/**
 * Read-only reports in plain SQL (D-043). Rules for every query here:
 * 1. "WHERE x.tenant_id = ?" with the tenant from the JWT, and joins always match tenant_id too;
 * 2. date ranges are calendar days in the ORGANIZATION's time zone, converted to [start, end) instants in Java;
 * 3. no writes, no business rules: reports only count what the modules stored.
 */
@Service
public class ReportService {

    static final int MAX_DAYS = 366;

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUserProvider;
    private final java.time.Clock clock;

    public ReportService(JdbcTemplate jdbc, CurrentUserProvider currentUserProvider, java.time.Clock clock) {
        this.jdbc = jdbc;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    /** Tenant, zone and the [start, end) instants of the requested days. */
    private record Range(UUID tenantId, ZoneId zone, LocalDate from, LocalDate to, Timestamp start, Timestamp end) {
        Period period() {
            return new Period(from, to, zone.getId());
        }
    }

    @Transactional(readOnly = true)
    public ReportViews.Operations operations(LocalDate from, LocalDate to) {
        Range r = range(from, to);
        ReportViews.ServiceRequestStats sr = jdbc.queryForObject("""
                SELECT
                  count(*) FILTER (WHERE created_at >= ? AND created_at < ?)                                     AS received,
                  count(*) FILTER (WHERE status = 'APPROVED' AND reviewed_at >= ? AND reviewed_at < ?)           AS approved,
                  count(*) FILTER (WHERE status = 'REJECTED' AND reviewed_at >= ? AND reviewed_at < ?)           AS rejected,
                  round((avg(extract(epoch FROM reviewed_at - created_at))
                         FILTER (WHERE reviewed_at >= ? AND reviewed_at < ?) / 3600)::numeric, 1)              AS avg_review
                FROM service_requests WHERE tenant_id = ?
                """, (rs, n) -> new ReportViews.ServiceRequestStats(rs.getLong("received"), rs.getLong("approved"),
                        rs.getLong("rejected"), rs.getBigDecimal("avg_review")),
                r.start, r.end, r.start, r.end, r.start, r.end, r.start, r.end, r.tenantId);
        ReportViews.WorkOrderStats wo = jdbc.queryForObject("""
                SELECT
                  count(*) FILTER (WHERE created_at >= ? AND created_at < ?)                                     AS created,
                  count(*) FILTER (WHERE completed_at >= ? AND completed_at < ?)                                 AS completed,
                  count(*) FILTER (WHERE status = 'CANCELLED')                                                   AS cancelled_now,
                  count(*) FILTER (WHERE status = 'OPEN')                                                        AS open_now,
                  count(*) FILTER (WHERE status = 'IN_PROGRESS')                                                 AS in_progress_now,
                  round((avg(extract(epoch FROM completed_at - started_at))
                         FILTER (WHERE completed_at >= ? AND completed_at < ?) / 3600)::numeric, 1)            AS avg_on_site,
                  round((avg(extract(epoch FROM completed_at - created_at))
                         FILTER (WHERE completed_at >= ? AND completed_at < ?) / 3600)::numeric, 1)            AS avg_total
                FROM work_orders WHERE tenant_id = ?
                """, (rs, n) -> new ReportViews.WorkOrderStats(rs.getLong("created"), rs.getLong("completed"),
                        rs.getLong("cancelled_now"), rs.getLong("open_now"), rs.getLong("in_progress_now"),
                        rs.getBigDecimal("avg_on_site"), rs.getBigDecimal("avg_total")),
                r.start, r.end, r.start, r.end, r.start, r.end, r.start, r.end, r.tenantId);
        return new ReportViews.Operations(r.period(), sr, wo);
    }

    /** Technicians with any activity in the period or any active job now; inactive ones too (history stays true). */
    @Transactional(readOnly = true)
    public ReportViews.Technicians technicians(LocalDate from, LocalDate to) {
        Range r = range(from, to);
        List<TechnicianRow> rows = jdbc.query("""
                SELECT u.id, u.full_name, u.status,
                  count(*) FILTER (WHERE a.status = 'ACCEPTED' AND w.completed_at >= ? AND w.completed_at < ?) AS completed,
                  round((avg(extract(epoch FROM w.completed_at - w.started_at))
                         FILTER (WHERE a.status = 'ACCEPTED' AND w.completed_at >= ? AND w.completed_at < ?)
                         / 3600)::numeric, 1)                                                               AS avg_on_site,
                  count(*) FILTER (WHERE a.status = 'DECLINED' AND a.responded_at >= ? AND a.responded_at < ?) AS declined,
                  count(*) FILTER (WHERE a.status IN ('PENDING', 'ACCEPTED') AND w.status IN ('OPEN', 'IN_PROGRESS'))
                                                                                                             AS active_now
                FROM users u
                JOIN work_order_assignments a ON a.tenant_id = u.tenant_id AND a.technician_id = u.id
                JOIN work_orders w ON w.tenant_id = a.tenant_id AND w.id = a.work_order_id
                WHERE u.tenant_id = ? AND u.role = 'TECHNICIAN'
                GROUP BY u.id, u.full_name, u.status
                HAVING count(*) FILTER (WHERE a.status = 'ACCEPTED' AND w.completed_at >= ? AND w.completed_at < ?) > 0
                    OR count(*) FILTER (WHERE a.status = 'DECLINED' AND a.responded_at >= ? AND a.responded_at < ?) > 0
                    OR count(*) FILTER (WHERE a.status IN ('PENDING', 'ACCEPTED') AND w.status IN ('OPEN', 'IN_PROGRESS')) > 0
                ORDER BY completed DESC, u.full_name
                """, (rs, n) -> new TechnicianRow(rs.getObject("id", UUID.class), rs.getString("full_name"),
                        rs.getString("status"), rs.getLong("completed"), rs.getBigDecimal("avg_on_site"),
                        rs.getLong("declined"), rs.getLong("active_now")),
                r.start, r.end, r.start, r.end, r.start, r.end, r.tenantId, r.start, r.end, r.start, r.end);
        return new ReportViews.Technicians(r.period(), rows);
    }

    /**
     * Invoiced = issued in the period (issue_date, VOID excluded). Collected = payments received in the period
     * (received_on), whichever invoice they belong to. Never mixed across currencies.
     */
    @Transactional(readOnly = true)
    public ReportViews.Revenue revenue(LocalDate from, LocalDate to) {
        Range r = range(from, to);
        Date f = Date.valueOf(r.from);
        Date t = Date.valueOf(r.to);
        Map<String, BigDecimal[]> totals = new LinkedHashMap<>(); // currency -> [count, invoiced, tax, collected]
        Map<String, Map<String, BigDecimal[]>> months = new LinkedHashMap<>(); // currency -> month -> [invoiced, collected]
        jdbc.query("""
                SELECT currency, to_char(issue_date, 'YYYY-MM') AS month, count(*) AS n, sum(total) AS invoiced,
                       sum(tax_total) AS tax
                FROM invoices
                WHERE tenant_id = ? AND status <> 'VOID' AND issue_date BETWEEN ? AND ?
                GROUP BY currency, month
                """, rs -> {
            String c = rs.getString("currency");
            BigDecimal[] tot = totals.computeIfAbsent(c, k -> zeros(4));
            tot[0] = tot[0].add(BigDecimal.valueOf(rs.getLong("n")));
            tot[1] = tot[1].add(rs.getBigDecimal("invoiced"));
            tot[2] = tot[2].add(rs.getBigDecimal("tax"));
            months.computeIfAbsent(c, k -> new java.util.TreeMap<>()).computeIfAbsent(rs.getString("month"),
                    k -> zeros(2))[0] = rs.getBigDecimal("invoiced");
        }, r.tenantId, f, t);
        jdbc.query("""
                SELECT i.currency, to_char(p.received_on, 'YYYY-MM') AS month, sum(p.amount) AS collected
                FROM invoice_payments p JOIN invoices i ON i.tenant_id = p.tenant_id AND i.id = p.invoice_id
                WHERE p.tenant_id = ? AND p.received_on BETWEEN ? AND ?
                GROUP BY i.currency, month
                """, rs -> {
            String c = rs.getString("currency");
            BigDecimal[] tot = totals.computeIfAbsent(c, k -> zeros(4));
            tot[3] = tot[3].add(rs.getBigDecimal("collected"));
            months.computeIfAbsent(c, k -> new java.util.TreeMap<>()).computeIfAbsent(rs.getString("month"),
                    k -> zeros(2))[1] = rs.getBigDecimal("collected");
        }, r.tenantId, f, t);
        List<CurrencyRevenue> out = new ArrayList<>();
        totals.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(e -> {
            BigDecimal[] v = e.getValue();
            List<Month> ms = months.get(e.getKey()).entrySet().stream()
                    .map(m -> new Month(m.getKey(), m.getValue()[0], m.getValue()[1])).toList();
            out.add(new CurrencyRevenue(e.getKey(), v[0].longValue(), v[1], v[2], v[3], ms));
        });
        return new ReportViews.Revenue(r.period(), out);
    }

    /** What customers owe today, by how late it is (days past due date, in the organization's time zone). */
    @Transactional(readOnly = true)
    public ReportViews.Receivables receivables() {
        UUID tenantId = tenantId();
        ZoneId zone = zone(tenantId);
        LocalDate today = LocalDate.now(clock.withZone(zone));
        List<Aging> rows = jdbc.query("""
                SELECT currency, count(*) AS n, sum(total - amount_paid) AS outstanding,
                  coalesce(sum(total - amount_paid) FILTER (WHERE due_date >= ?), 0)                         AS not_due,
                  coalesce(sum(total - amount_paid) FILTER (WHERE ? - due_date BETWEEN 1 AND 30), 0)         AS d30,
                  coalesce(sum(total - amount_paid) FILTER (WHERE ? - due_date BETWEEN 31 AND 60), 0)        AS d60,
                  coalesce(sum(total - amount_paid) FILTER (WHERE ? - due_date BETWEEN 61 AND 90), 0)        AS d90,
                  coalesce(sum(total - amount_paid) FILTER (WHERE ? - due_date > 90), 0)                     AS over90
                FROM invoices
                WHERE tenant_id = ? AND status IN ('ISSUED', 'PARTIALLY_PAID')
                GROUP BY currency ORDER BY currency
                """, (rs, n) -> new Aging(rs.getString("currency"), rs.getLong("n"), rs.getBigDecimal("outstanding"),
                        rs.getBigDecimal("not_due"), rs.getBigDecimal("d30"), rs.getBigDecimal("d60"),
                        rs.getBigDecimal("d90"), rs.getBigDecimal("over90")),
                Date.valueOf(today), Date.valueOf(today), Date.valueOf(today), Date.valueOf(today), Date.valueOf(today),
                tenantId);
        return new ReportViews.Receivables(today, zone.getId(), rows);
    }

    @Transactional(readOnly = true)
    public ReportViews.Inventory inventory(LocalDate from, LocalDate to) {
        Range r = range(from, to);
        List<WarehouseValue> warehouses = jdbc.query("""
                SELECT w.id, w.code, w.name, coalesce(sum(s.quantity * i.unit_price), 0) AS value
                FROM warehouses w
                LEFT JOIN stock_levels s ON s.tenant_id = w.tenant_id AND s.warehouse_id = w.id
                LEFT JOIN inventory_items i ON i.tenant_id = s.tenant_id AND i.id = s.item_id
                WHERE w.tenant_id = ?
                GROUP BY w.id, w.code, w.name ORDER BY w.code
                """, (rs, n) -> new WarehouseValue(rs.getObject("id", UUID.class), rs.getString("code"),
                        rs.getString("name"), rs.getBigDecimal("value").setScale(2, java.math.RoundingMode.HALF_UP)),
                r.tenantId);
        List<PartUsage> parts = jdbc.query("""
                SELECT i.id, i.sku, i.name, i.unit, sum(-m.quantity_change) AS used,
                       round(sum(-m.quantity_change) * i.unit_price, 2) AS value
                FROM stock_movements m JOIN inventory_items i ON i.tenant_id = m.tenant_id AND i.id = m.item_id
                WHERE m.tenant_id = ? AND m.type IN ('ISSUE_TO_WORK_ORDER', 'RETURN_FROM_WORK_ORDER')
                  AND m.created_at >= ? AND m.created_at < ?
                GROUP BY i.id, i.sku, i.name, i.unit, i.unit_price
                HAVING sum(-m.quantity_change) > 0
                ORDER BY used DESC, i.sku
                LIMIT 10
                """, (rs, n) -> new PartUsage(rs.getObject("id", UUID.class), rs.getString("sku"), rs.getString("name"),
                        rs.getString("unit"), rs.getBigDecimal("used"), rs.getBigDecimal("value")),
                r.tenantId, r.start, r.end);
        return new ReportViews.Inventory(r.period(), warehouses, parts);
    }

    // ---------------------------------------------------------------- helpers

    private Range range(LocalDate from, LocalDate to) {
        if (from == null || to == null) {
            throw new InvalidRequestException("from and to are required (YYYY-MM-DD)");
        }
        if (to.isBefore(from)) {
            throw new InvalidRequestException("to must not be before from");
        }
        if (ChronoUnit.DAYS.between(from, to) >= MAX_DAYS) {
            throw new InvalidRequestException("A report covers at most " + MAX_DAYS + " days");
        }
        UUID tenantId = tenantId();
        ZoneId zone = zone(tenantId);
        Instant start = from.atStartOfDay(zone).toInstant();
        Instant end = to.plusDays(1).atStartOfDay(zone).toInstant();
        return new Range(tenantId, zone, from, to, Timestamp.from(start), Timestamp.from(end));
    }

    private ZoneId zone(UUID tenantId) {
        return ZoneId.of(jdbc.queryForObject("SELECT time_zone FROM tenants WHERE id = ?", String.class, tenantId));
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }

    private static BigDecimal[] zeros(int n) {
        BigDecimal[] a = new BigDecimal[n];
        java.util.Arrays.fill(a, BigDecimal.ZERO.setScale(2));
        return a;
    }
}
