package com.opspilot.reporting;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.Csv;

/**
 * CSV exports for the office (D-077): customers, work orders, invoices, stock. Opens in Excel and Google Sheets.
 * Plain read-only SQL like the reports (D-043); every query is filtered by the caller's organization from the token.
 * Times are written in the organization's time zone, money as plain numbers so spreadsheets can add them up.
 */
@RestController
@PreAuthorize("hasRole('MANAGER')")
public class ExportController {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUser;

    public ExportController(JdbcTemplate jdbc, CurrentUserProvider currentUser) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
    }

    private interface RowMapper {
        List<Object> map(ResultSet rs) throws SQLException;
    }

    private record Export(List<String> header, String sql, RowMapper mapper) {
    }

    @GetMapping("/api/v1/exports/{name}.csv")
    @Transactional(readOnly = true)
    public void export(@PathVariable String name, HttpServletResponse response) throws IOException {
        UUID tenantId = currentUser.require().requireTenantId();
        Object[] tenantRow = jdbc.queryForObject("SELECT code, time_zone FROM tenants WHERE id = ?",
                (rs, n) -> new Object[] {rs.getString(1), rs.getString(2)}, tenantId);
        ZoneId zone = ZoneId.of((String) tenantRow[1]);
        Export export = switch (name) {
            case "customers" -> customers();
            case "work-orders" -> workOrders(zone);
            case "invoices" -> invoices();
            case "stock" -> stock();
            default -> throw new ResourceNotFoundException("Export", name);
        };

        String file = "%s-%s-%s.csv".formatted(tenantRow[0], name, LocalDate.now(zone));
        response.setContentType("text/csv;charset=UTF-8");
        response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + file + "\"");
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        Writer out = new OutputStreamWriter(response.getOutputStream(), StandardCharsets.UTF_8);
        out.write(Csv.BOM);
        Csv.row(out, export.header());
        List<IOException> failure = new ArrayList<>();
        // streamed row by row: a big organization's history never sits in memory at once
        jdbc.query(export.sql(), rs -> {
            try {
                Csv.row(out, export.mapper().map(rs));
            } catch (IOException e) {
                failure.add(e);
                throw new SQLException("client went away", e);
            }
        }, tenantId);
        out.flush();
        if (!failure.isEmpty()) {
            throw failure.get(0);
        }
    }

    private static Export customers() {
        return new Export(List.of("Name", "Type", "Status", "Email", "Phone", "Address line 1", "Address line 2", "City",
                "State", "Postal code", "Country", "Tax ID"), """
                SELECT name, type, status, email, phone, address_line1, address_line2, city, state, postal_code,
                       country_code, tax_id
                FROM customers WHERE tenant_id = ? ORDER BY lower(name), id""",
                rs -> cells(rs, 12));
    }

    private static Export workOrders(ZoneId zone) {
        return new Export(List.of("Number", "Title", "Customer", "Status", "Priority", "Technicians", "Scheduled start",
                "Scheduled end", "Started", "Completed", "Created"), """
                SELECT w.work_order_number, w.title, c.name AS customer, w.status, w.priority,
                       (SELECT string_agg(u.full_name, '; ' ORDER BY u.full_name)
                          FROM work_order_assignments a JOIN users u ON u.id = a.technician_id AND u.tenant_id = a.tenant_id
                         WHERE a.work_order_id = w.id AND a.tenant_id = w.tenant_id AND a.status NOT IN ('DECLINED', 'REMOVED')) AS technicians,
                       w.scheduled_start, w.scheduled_end, w.started_at, w.completed_at, w.created_at
                FROM work_orders w JOIN customers c ON c.id = w.customer_id AND c.tenant_id = w.tenant_id
                WHERE w.tenant_id = ? ORDER BY w.work_order_number""",
                rs -> {
                    List<Object> row = new ArrayList<>();
                    row.add("WO-%06d".formatted(rs.getLong(1)));
                    for (int i = 2; i <= 6; i++) {
                        row.add(rs.getString(i));
                    }
                    for (int i = 7; i <= 11; i++) {
                        row.add(time(rs.getTimestamp(i), zone));
                    }
                    return row;
                });
    }

    private static Export invoices() {
        return new Export(List.of("Number", "Status", "Customer", "Customer tax ID", "Issue date", "Due date", "Currency",
                "Subtotal", "Tax", "Total", "Paid", "Balance due"), """
                SELECT i.number, i.status, c.name, c.tax_id, i.issue_date, i.due_date, i.currency,
                       i.subtotal, i.tax_total, i.total, i.amount_paid, i.total - i.amount_paid
                FROM invoices i JOIN customers c ON c.id = i.customer_id AND c.tenant_id = i.tenant_id
                WHERE i.tenant_id = ? ORDER BY i.number NULLS LAST, i.created_at""",
                rs -> {
                    List<Object> row = cells(rs, 12);
                    long number = rs.getLong(1);
                    row.set(0, rs.wasNull() ? "Draft" : "INV-%06d".formatted(number));
                    return row;
                });
    }

    private static Export stock() {
        return new Export(List.of("Store or van", "Type", "SKU", "Item", "Unit", "Quantity", "Reorder level",
                "Unit price"), """
                SELECT w.name, w.type, i.sku, i.name, i.unit, s.quantity, i.reorder_level, i.unit_price
                FROM stock_levels s
                JOIN warehouses w ON w.id = s.warehouse_id AND w.tenant_id = s.tenant_id
                JOIN inventory_items i ON i.id = s.item_id AND i.tenant_id = s.tenant_id
                WHERE s.tenant_id = ? ORDER BY w.code, i.sku""",
                rs -> cells(rs, 8));
    }

    private static List<Object> cells(ResultSet rs, int count) throws SQLException {
        List<Object> row = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            row.add(rs.getObject(i));
        }
        return row;
    }

    private static String time(Timestamp t, ZoneId zone) {
        return t == null ? "" : TIME.format(t.toInstant().atZone(zone));
    }
}
