package com.opspilot.quote;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.asset.AssetDirectory;
import com.opspilot.asset.AssetRef;
import com.opspilot.billing.Money;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.persistence.TenantCounters;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.PageResponse.PageMetadata;
import com.opspilot.common.web.References;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.quote.QuoteDtos.LineInput;
import com.opspilot.quote.QuoteDtos.LineView;
import com.opspilot.quote.QuoteDtos.QuoteSummary;
import com.opspilot.quote.QuoteDtos.QuoteView;
import com.opspilot.quote.QuoteDtos.Ref;
import com.opspilot.quote.QuoteDtos.SaveQuote;
import com.opspilot.workorder.WorkOrderPriority;
import com.opspilot.workorder.WorkOrderRef;
import com.opspilot.workorder.WorkOrderService;

/**
 * Quotes (D-079). The office writes a draft, sends it; the customer approves or declines it in the portal; an
 * approved quote becomes a job with one click. Every query is filtered by the organization from the token, and the
 * portal side additionally by the customer the login belongs to. Plain SQL like the reports and attachments.
 */
@Service
public class QuoteService {

    static final String COUNTER = "quote";

    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUser;
    private final CustomerDirectory customers;
    private final AssetDirectory assets;
    private final TenantCounters counters;
    private final WorkOrderService workOrders;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public QuoteService(JdbcTemplate jdbc, CurrentUserProvider currentUser, CustomerDirectory customers,
                        AssetDirectory assets, TenantCounters counters, WorkOrderService workOrders,
                        ApplicationEventPublisher events, Clock clock) {
        this.jdbc = jdbc;
        this.currentUser = currentUser;
        this.customers = customers;
        this.assets = assets;
        this.counters = counters;
        this.workOrders = workOrders;
        this.events = events;
        this.clock = clock;
    }

    // ------------------------------------------------------------------ office

    @Transactional(readOnly = true)
    public PageResponse<QuoteSummary> list(String status, UUID customerId, String q, int page, int size) {
        UUID tenantId = currentUser.require().requireTenantId();
        return summaries(tenantId, status, customerId, q, page, size, false);
    }

    @Transactional(readOnly = true)
    public QuoteView get(UUID id) {
        UUID tenantId = currentUser.require().requireTenantId();
        return view(tenantId, row(tenantId, id, false));
    }

    @Transactional
    public QuoteView create(SaveQuote body) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        checkParties(tenantId, body);
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                INSERT INTO quotes (id, tenant_id, number, customer_id, asset_id, title, notes, status, currency,
                                    valid_until, created_at, updated_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?)""",
                id, tenantId, counters.next(tenantId, COUNTER), body.customerId(), body.assetId(), body.title().trim(),
                blankToNull(body.notes()), body.currency(), body.validUntil(), now, now, me.userId());
        writeLines(tenantId, id, body.lines());
        return view(tenantId, row(tenantId, id, false));
    }

    /** Only a draft can be changed; once sent, the customer may already be reading it. */
    @Transactional
    public QuoteView update(UUID id, SaveQuote body) {
        UUID tenantId = currentUser.require().requireTenantId();
        Row r = lock(tenantId, id);
        checkVersion(r, body.version());
        requireStatus(r, "DRAFT", "Only a draft quote can be changed. Cancel it and make a new one.");
        checkParties(tenantId, body);
        jdbc.update("""
                UPDATE quotes SET customer_id = ?, asset_id = ?, title = ?, notes = ?, currency = ?, valid_until = ?,
                       updated_at = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?""",
                body.customerId(), body.assetId(), body.title().trim(), blankToNull(body.notes()), body.currency(),
                body.validUntil(), Timestamp.from(clock.instant()), tenantId, id);
        jdbc.update("DELETE FROM quote_lines WHERE tenant_id = ? AND quote_id = ?", tenantId, id);
        writeLines(tenantId, id, body.lines());
        return view(tenantId, row(tenantId, id, false));
    }

    @Transactional
    public QuoteView send(UUID id, long version) {
        UUID tenantId = currentUser.require().requireTenantId();
        Row r = lock(tenantId, id);
        checkVersion(r, version);
        requireStatus(r, "DRAFT", "This quote was already sent.");
        if (r.validUntil().isBefore(today(tenantId))) {
            throw new BusinessRuleViolationException("The 'valid until' date has passed. Change it before sending.");
        }
        jdbc.update("UPDATE quotes SET status = 'SENT', sent_at = ?, updated_at = ?, version = version + 1 WHERE tenant_id = ? AND id = ?",
                Timestamp.from(clock.instant()), Timestamp.from(clock.instant()), tenantId, id);
        events.publishEvent(new QuoteEvents.Sent(tenantId, id, reference(r.number()), r.title(), r.customerId(),
                r.currency(), r.total(), r.validUntil()));
        return view(tenantId, row(tenantId, id, false));
    }

    @Transactional
    public QuoteView cancel(UUID id, long version) {
        UUID tenantId = currentUser.require().requireTenantId();
        Row r = lock(tenantId, id);
        checkVersion(r, version);
        if (!r.status().equals("DRAFT") && !r.status().equals("SENT")) {
            throw new BusinessRuleViolationException("Only a draft or a sent quote can be cancelled.");
        }
        jdbc.update("UPDATE quotes SET status = 'CANCELLED', updated_at = ?, version = version + 1 WHERE tenant_id = ? AND id = ?",
                Timestamp.from(clock.instant()), tenantId, id);
        return view(tenantId, row(tenantId, id, false));
    }

    /** The approved work becomes a job: one job per quote (also a unique index). */
    @Transactional
    public QuoteView createJob(UUID id, long version, List<UUID> technicianIds) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        Row r = lock(tenantId, id);
        checkVersion(r, version);
        requireStatus(r, "APPROVED", "Only an approved quote can become a job.");
        if (r.workOrderId() != null) {
            throw new ConflictException(reference(r.number()) + " already has a job");
        }
        StringBuilder description = new StringBuilder("Approved quote ").append(reference(r.number())).append(":\n");
        for (LineView l : lines(tenantId, id)) {
            description.append("- ").append(l.description()).append(" x ").append(l.quantity().stripTrailingZeros().toPlainString()).append('\n');
        }
        if (r.notes() != null) {
            description.append('\n').append(r.notes());
        }
        String text = description.length() > 4000 ? description.substring(0, 4000) : description.toString();
        WorkOrderRef job = workOrders.createFor(tenantId, r.customerId(), r.assetId(), r.title(), text,
                WorkOrderPriority.MEDIUM, technicianIds, me.userId());
        jdbc.update("UPDATE quotes SET work_order_id = ?, updated_at = ?, version = version + 1 WHERE tenant_id = ? AND id = ?",
                job.id(), Timestamp.from(clock.instant()), tenantId, id);
        return view(tenantId, row(tenantId, id, false));
    }

    // ------------------------------------------------------------------ portal (customer login)

    @Transactional(readOnly = true)
    public PageResponse<QuoteSummary> listMine(int page, int size) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        UUID customerId = myCustomer(tenantId, me);
        return summaries(tenantId, null, customerId, null, page, size, true);
    }

    @Transactional(readOnly = true)
    public QuoteView getMine(UUID id) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        Row r = mine(tenantId, me, row(tenantId, id, false));
        return view(tenantId, r);
    }

    @Transactional
    public QuoteView approve(UUID id) {
        return decide(id, true, null);
    }

    @Transactional
    public QuoteView decline(UUID id, String reason) {
        return decide(id, false, reason.trim());
    }

    private QuoteView decide(UUID id, boolean approved, String reason) {
        CurrentUser me = currentUser.require();
        UUID tenantId = me.requireTenantId();
        Row r = mine(tenantId, me, lock(tenantId, id));
        requireStatus(r, "SENT", r.status().equals("CANCELLED") ? "This quote was withdrawn by the company."
                : "You have already answered this quote.");
        if (r.validUntil().isBefore(today(tenantId))) {
            throw new BusinessRuleViolationException("This quote has expired. Ask the company for a new one.");
        }
        String name = jdbc.queryForObject("SELECT full_name FROM users WHERE tenant_id = ? AND id = ?", String.class,
                tenantId, me.userId());
        Timestamp now = Timestamp.from(clock.instant());
        jdbc.update("""
                UPDATE quotes SET status = ?, decided_at = ?, decided_by = ?, decided_by_name = ?, decline_reason = ?,
                       updated_at = ?, version = version + 1
                WHERE tenant_id = ? AND id = ?""",
                approved ? "APPROVED" : "DECLINED", now, me.userId(), name, reason, now, tenantId, id);
        CustomerRef customer = customers.require(tenantId, r.customerId());
        events.publishEvent(new QuoteEvents.Decided(tenantId, id, reference(r.number()), r.title(), customer.name(),
                approved, reason));
        return view(tenantId, row(tenantId, id, false));
    }

    // ------------------------------------------------------------------ helpers

    record Row(UUID id, long number, UUID customerId, UUID assetId, String title, String notes, String status,
               String currency, LocalDate validUntil, BigDecimal subtotal, BigDecimal taxTotal, BigDecimal total,
               Instant sentAt, Instant decidedAt, String decidedByName, String declineReason, UUID workOrderId,
               Instant createdAt, long version) {
    }

    private static final String SELECT = """
            SELECT id, number, customer_id, asset_id, title, notes, status, currency, valid_until, subtotal, tax_total,
                   total, sent_at, decided_at, decided_by_name, decline_reason, work_order_id, created_at, version
            FROM quotes WHERE tenant_id = ? AND id = ?""";

    private Row row(UUID tenantId, UUID id, boolean forUpdate) {
        List<Row> rows = jdbc.query(forUpdate ? SELECT + " FOR UPDATE" : SELECT, QuoteService::mapRow, tenantId, id);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("Quote", id);
        }
        return rows.get(0);
    }

    private Row lock(UUID tenantId, UUID id) {
        return row(tenantId, id, true);
    }

    private static Row mapRow(ResultSet rs, int n) throws SQLException {
        return new Row(rs.getObject(1, UUID.class), rs.getLong(2), rs.getObject(3, UUID.class), rs.getObject(4, UUID.class),
                rs.getString(5), rs.getString(6), rs.getString(7), rs.getString(8), rs.getObject(9, LocalDate.class),
                rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), instant(rs.getTimestamp(13)),
                instant(rs.getTimestamp(14)), rs.getString(15), rs.getString(16), rs.getObject(17, UUID.class),
                instant(rs.getTimestamp(18)), rs.getLong(19));
    }

    /** A customer login sees only its own company's quotes, and never drafts: anything else is "not found". */
    private Row mine(UUID tenantId, CurrentUser me, Row r) {
        UUID customerId = myCustomer(tenantId, me);
        if (!r.customerId().equals(customerId) || r.status().equals("DRAFT")) {
            throw new ResourceNotFoundException("Quote", r.id());
        }
        return r;
    }

    private UUID myCustomer(UUID tenantId, CurrentUser me) {
        return customers.customerIdOfLogin(tenantId, me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", me.userId()));
    }

    private PageResponse<QuoteSummary> summaries(UUID tenantId, String status, UUID customerId, String q, int page,
                                                 int size, boolean portal) {
        int pageSize = Math.min(Math.max(size, 1), 100);
        int pageNumber = Math.max(page, 0);
        StringBuilder where = new StringBuilder(" WHERE q.tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (portal) {
            where.append(" AND q.status <> 'DRAFT'");
        }
        if (status != null && !status.isBlank()) {
            where.append(" AND q.status = ?");
            args.add(status);
        }
        if (customerId != null) {
            where.append(" AND q.customer_id = ?");
            args.add(customerId);
        }
        if (q != null && !q.isBlank()) {
            where.append(" AND (q.number = ? OR q.title ILIKE ? OR c.name ILIKE ?)");
            String like = "%" + q.trim().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(References.number(q, "QT"));
            args.add(like);
            args.add(like);
        }
        String from = " FROM quotes q JOIN customers c ON c.tenant_id = q.tenant_id AND c.id = q.customer_id";
        Long total = jdbc.queryForObject("SELECT count(*)" + from + where, Long.class, args.toArray());
        LocalDate today = today(tenantId);
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(pageSize);
        pageArgs.add((long) pageNumber * pageSize);
        List<QuoteSummary> content = jdbc.query("""
                SELECT q.id, q.number, c.id, c.name, q.title, q.status, q.currency, q.total, q.valid_until, q.created_at"""
                + from + where + " ORDER BY q.created_at DESC, q.id LIMIT ? OFFSET ?",
                (rs, n) -> {
                    String st = rs.getString(6);
                    LocalDate until = rs.getObject(9, LocalDate.class);
                    return new QuoteSummary(rs.getObject(1, UUID.class), reference(rs.getLong(2)),
                            new Ref(rs.getObject(3, UUID.class), rs.getString(4)), rs.getString(5), st,
                            expired(st, until, today), rs.getString(7), rs.getBigDecimal(8), until,
                            instant(rs.getTimestamp(10)));
                }, pageArgs.toArray());
        long count = total == null ? 0 : total;
        return new PageResponse<>(content, new PageMetadata(pageNumber, pageSize, count,
                (int) ((count + pageSize - 1) / pageSize)));
    }

    private QuoteView view(UUID tenantId, Row r) {
        CustomerRef customer = customers.require(tenantId, r.customerId());
        Ref asset = null;
        if (r.assetId() != null) {
            AssetRef a = assets.require(tenantId, r.assetId());
            asset = new Ref(a.id(), a.name());
        }
        Ref job = null;
        if (r.workOrderId() != null) {
            Long number = jdbc.queryForObject("SELECT work_order_number FROM work_orders WHERE tenant_id = ? AND id = ?",
                    Long.class, tenantId, r.workOrderId());
            job = new Ref(r.workOrderId(), "WO-%06d".formatted(number));
        }
        return new QuoteView(r.id(), reference(r.number()), new Ref(customer.id(), customer.name()), asset, r.title(),
                r.notes(), r.status(), expired(r.status(), r.validUntil(), today(tenantId)), r.currency(),
                r.validUntil(), r.subtotal(), r.taxTotal(), r.total(), lines(tenantId, r.id()), r.sentAt(),
                r.decidedAt(), r.decidedByName(), r.declineReason(), job, r.createdAt(), r.version());
    }

    private List<LineView> lines(UUID tenantId, UUID quoteId) {
        return jdbc.query("""
                SELECT position, description, quantity, unit_price, tax_rate, line_subtotal, line_tax
                FROM quote_lines WHERE tenant_id = ? AND quote_id = ? ORDER BY position""",
                (rs, n) -> new LineView(rs.getInt(1), rs.getString(2), rs.getBigDecimal(3), rs.getBigDecimal(4),
                        rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBigDecimal(7)), tenantId, quoteId);
    }

    /** Lines priced with the invoice rounding rules; the quote totals are plain sums of the rounded lines. */
    private void writeLines(UUID tenantId, UUID quoteId, List<LineInput> lines) {
        BigDecimal subtotal = Money.ZERO;
        BigDecimal tax = Money.ZERO;
        int position = 1;
        for (LineInput l : lines) {
            BigDecimal rate = l.taxRate() == null ? BigDecimal.ZERO : l.taxRate();
            BigDecimal lineSubtotal = Money.lineSubtotal(l.quantity(), l.unitPrice());
            BigDecimal lineTax = Money.lineTax(lineSubtotal, rate);
            jdbc.update("""
                    INSERT INTO quote_lines (id, tenant_id, quote_id, position, description, quantity, unit_price,
                                             tax_rate, line_subtotal, line_tax)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    UUID.randomUUID(), tenantId, quoteId, position++, l.description().trim(), l.quantity(),
                    l.unitPrice(), rate, lineSubtotal, lineTax);
            subtotal = subtotal.add(lineSubtotal);
            tax = tax.add(lineTax);
        }
        jdbc.update("UPDATE quotes SET subtotal = ?, tax_total = ?, total = ? WHERE tenant_id = ? AND id = ?",
                subtotal, tax, subtotal.add(tax), tenantId, quoteId);
    }

    private void checkParties(UUID tenantId, SaveQuote body) {
        CustomerRef customer = customers.require(tenantId, body.customerId());
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer '" + customer.name() + "' is inactive");
        }
        if (body.assetId() != null) {
            AssetRef asset = assets.require(tenantId, body.assetId());
            if (!asset.customerId().equals(body.customerId())) {
                throw new ResourceNotFoundException("Asset", body.assetId());
            }
        }
    }

    private static void checkVersion(Row r, Long version) {
        if (version == null) {
            throw new InvalidRequestException("version is required");
        }
        if (!Objects.equals(r.version(), version)) {
            throw new ConflictException("This quote was modified by someone else. Reload and try again.");
        }
    }

    private static void requireStatus(Row r, String status, String message) {
        if (!r.status().equals(status)) {
            throw new BusinessRuleViolationException(message);
        }
    }

    private LocalDate today(UUID tenantId) {
        String zone = jdbc.queryForObject("SELECT time_zone FROM tenants WHERE id = ?", String.class, tenantId);
        return LocalDate.now(clock.withZone(ZoneId.of(zone)));
    }

    static boolean expired(String status, LocalDate validUntil, LocalDate today) {
        return "SENT".equals(status) && validUntil.isBefore(today);
    }

    static String reference(long number) {
        return "QT-%06d".formatted(number);
    }

    private static Instant instant(Timestamp t) {
        return t == null ? null : t.toInstant();
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
