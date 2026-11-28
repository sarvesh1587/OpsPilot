package com.opspilot.billing;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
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
import com.opspilot.billing.dto.InvoiceRequests;
import com.opspilot.billing.dto.InvoiceViews;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.persistence.TenantCounters;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.common.web.References;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.customer.CustomerRef;
import com.opspilot.inventory.PartsDirectory;
import com.opspilot.workorder.WorkOrderDirectory;
import com.opspilot.workorder.WorkOrderRef;
import com.opspilot.workorder.WorkOrderStatus;

/** Staff billing (ADMIN, MANAGER). Contract: API_DOCUMENTATION.md section 13; decisions D-037 to D-039. */
@Service
public class InvoiceService {

    static final String COUNTER = "INVOICE";
    private static final Set<String> SORTABLE = Set.of("createdAt", "issueDate", "dueDate", "number", "total", "status");

    private final ApplicationEventPublisher events;
    private final InvoiceRepository invoices;
    private final InvoicePaymentRepository payments;
    private final CustomerDirectory customers;
    private final WorkOrderDirectory workOrders;
    private final PartsDirectory parts;
    private final TenantCounters counters;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;
    private final io.micrometer.core.instrument.MeterRegistry metrics;

    public InvoiceService(InvoiceRepository invoices, InvoicePaymentRepository payments, CustomerDirectory customers,
                          WorkOrderDirectory workOrders, PartsDirectory parts, TenantCounters counters,
                          CurrentUserProvider currentUserProvider, Clock clock, ApplicationEventPublisher events,
                          io.micrometer.core.instrument.MeterRegistry metrics) {
        this.invoices = invoices;
        this.payments = payments;
        this.customers = customers;
        this.workOrders = workOrders;
        this.parts = parts;
        this.counters = counters;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.events = events;
        this.metrics = metrics;
    }

    @Transactional
    public InvoiceViews.Detail create(InvoiceRequests.Create r) {
        UUID tenantId = tenantId();
        CustomerRef customer = customers.require(tenantId, r.customerId());
        if (!customer.isActive()) {
            throw new BusinessRuleViolationException("Customer " + customer.name() + " is not active");
        }
        Invoice invoice = Invoice.draft(tenantId, customer.id(), null, r.currency(), blank(r.notes()));
        invoice.editDraft(r.currency(), blank(r.notes()), lineInputs(tenantId, r.lines()));
        return detail(tenantId, invoices.saveAndFlush(invoice));
    }

    /**
     * Draft from a COMPLETED job. Part lines copy each item's price NOW (D-037): later catalog changes don't rewrite the
     * invoice. One live (non-VOID) invoice per job; the partial unique index uq_invoices_work_order_live backs this up.
     */
    @Transactional
    public InvoiceViews.Detail fromWorkOrder(InvoiceRequests.FromWorkOrder r) {
        UUID tenantId = tenantId();
        WorkOrderRef job = workOrders.require(tenantId, r.workOrderId());
        if (job.status() != WorkOrderStatus.COMPLETED) {
            throw new BusinessRuleViolationException("Only COMPLETED jobs can be invoiced; " + job.reference() + " is "
                    + job.status());
        }
        invoices.findLiveForWorkOrder(tenantId, job.id()).ifPresent(existing -> {
            throw new ConflictException(job.reference() + " already has an invoice ("
                    + (existing.reference() == null ? "draft" : existing.reference()) + ")");
        });
        BigDecimal partsTax = r.partsTaxRate() == null ? BigDecimal.ZERO : r.partsTaxRate();
        List<InvoiceLine.Input> lines = new ArrayList<>();
        for (PartsDirectory.UsedPart p : parts.usedOn(tenantId, job.id())) {
            lines.add(new InvoiceLine.Input(LineKind.PART, p.itemId(), p.sku() + " " + p.name(), p.quantity(),
                    p.unitPrice(), partsTax));
        }
        lines.addAll(lineInputs(tenantId, r.lines()));
        Invoice invoice = Invoice.draft(tenantId, job.customerId(), job.id(), r.currency(), blank(r.notes()));
        invoice.editDraft(r.currency(), blank(r.notes()), lines);
        return detail(tenantId, invoices.saveAndFlush(invoice));
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceViews.Summary> list(UUID customerId, InvoiceStatus status, String q, boolean overdue,
                                                   Pageable requested) {
        UUID tenantId = tenantId();
        Pageable pageable = Pageables.restrict(requested, SORTABLE, Sort.by(Sort.Direction.DESC, "createdAt"));
        Long number = q == null || q.isBlank() ? null : References.number(q, "INV");
        LocalDate today = today();
        Page<Invoice> page = invoices.search(tenantId, customerId, status, number, overdue, today, pageable);
        Map<UUID, CustomerRef> names = customers.findAll(tenantId,
                page.getContent().stream().map(Invoice::getCustomerId).distinct().toList());
        Map<UUID, WorkOrderRef> jobs = workOrders.findAll(tenantId,
                page.getContent().stream().map(Invoice::getWorkOrderId).filter(Objects::nonNull).distinct().toList());
        return PageResponse.of(page, i -> InvoiceMapper.summary(i, names.get(i.getCustomerId()),
                i.getWorkOrderId() == null ? null : jobs.get(i.getWorkOrderId()), today));
    }

    @Transactional(readOnly = true)
    public InvoiceViews.Detail get(UUID id) {
        UUID tenantId = tenantId();
        return detail(tenantId, load(tenantId, id));
    }

    @Transactional
    public InvoiceViews.Detail updateDraft(UUID id, InvoiceRequests.UpdateDraft r) {
        UUID tenantId = tenantId();
        Invoice invoice = load(tenantId, id);
        checkVersion(invoice, r.version());
        invoice.editDraft(r.currency(), blank(r.notes()), lineInputs(tenantId, r.lines()));
        return detail(tenantId, invoices.saveAndFlush(invoice));
    }

    /**
     * The number is taken only now, inside the same transaction as the status change: if issuing fails, the counter
     * increment rolls back too, so issued invoices are numbered without gaps (drafts never use numbers).
     */
    @Transactional
    public InvoiceViews.Detail issue(UUID id, InvoiceRequests.Issue r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Invoice invoice = load(tenantId, id);
        checkVersion(invoice, r.version());
        if (invoice.getStatus() != InvoiceStatus.DRAFT) {
            throw new BusinessRuleViolationException("Only DRAFT invoices can be issued; " + invoice.reference() + " is "
                    + invoice.getStatus());
        }
        if (r.dueDate().isBefore(r.issueDate())) {
            throw new InvalidRequestException("dueDate must not be before issueDate");
        }
        invoice.issue(counters.next(tenantId, COUNTER), r.issueDate(), r.dueDate(), me.userId(), clock.instant());
        Invoice saved = invoices.saveAndFlush(invoice);
        // a count only: amounts are business data and differ by currency; reports (D-043) show them
        metrics.counter("opspilot.invoices.issued").increment();
        events.publishEvent(new InvoiceIssuedEvent(tenantId, saved.getId(), saved.reference(), saved.getCustomerId(),
                saved.getCurrency(), saved.getTotal(), saved.getDueDate()));
        return detail(tenantId, saved);
    }

    @Transactional
    public InvoiceViews.Detail voidInvoice(UUID id, InvoiceRequests.VoidInvoice r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Invoice invoice = invoices.findForUpdate(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", id));
        checkVersion(invoice, r.version());
        invoice.voidInvoice(r.reason().trim(), me.userId(), clock.instant());
        return detail(tenantId, invoices.saveAndFlush(invoice));
    }

    /**
     * Locks the invoice row (SELECT ... FOR UPDATE): two cashiers recording 600 each on a 1000 balance at the same moment
     * run one after the other, and the second sees a 400 balance and gets 422. No version from the client: a payment
     * is "money arrived", not an edit of a screen.
     */
    @Transactional
    public InvoiceViews.Detail recordPayment(UUID id, InvoiceRequests.Payment r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        if (r.method() == PaymentMethod.ONLINE) {
            throw new InvalidRequestException("ONLINE payments are recorded by the online payment itself, not by hand");
        }
        if (r.receivedOn().isAfter(today().plusDays(1))) { // +1: the organization may be ahead of UTC
            throw new InvalidRequestException("receivedOn can't be in the future");
        }
        Invoice invoice = invoices.findForUpdate(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", id));
        invoice.recordPayment(r.amount());
        payments.save(new InvoicePayment(invoice, r.amount(), r.method(), blank(r.reference()), r.receivedOn(),
                blank(r.note()), clock.instant(), me.userId()));
        return detail(tenantId, invoices.saveAndFlush(invoice));
    }

    // ---------------------------------------------------------------- helpers

    private List<InvoiceLine.Input> lineInputs(UUID tenantId, List<InvoiceRequests.Line> lines) {
        if (lines == null) {
            return List.of();
        }
        List<UUID> itemIds = new ArrayList<>();
        List<InvoiceLine.Input> out = new ArrayList<>();
        for (InvoiceRequests.Line l : lines) {
            if (l.kind() == LineKind.PART && l.itemId() == null) {
                throw new InvalidRequestException("PART lines need an itemId");
            }
            if (l.kind() != LineKind.PART && l.itemId() != null) {
                throw new InvalidRequestException("Only PART lines can have an itemId");
            }
            if (l.itemId() != null) {
                itemIds.add(l.itemId());
            }
            out.add(new InvoiceLine.Input(l.kind(), l.itemId(), l.description(), l.quantity(), l.unitPrice(),
                    l.taxRate()));
        }
        parts.requireItems(tenantId, itemIds); // another organization's item id -> 404
        return out;
    }

    private InvoiceViews.Detail detail(UUID tenantId, Invoice i) {
        CustomerRef customer = customers.findAll(tenantId, List.of(i.getCustomerId())).get(i.getCustomerId());
        WorkOrderRef job = i.getWorkOrderId() == null ? null : workOrders.require(tenantId, i.getWorkOrderId());
        return InvoiceMapper.detail(i, payments.findByTenantIdAndInvoiceIdOrderByRecordedAtAsc(tenantId, i.getId()),
                customer, job, today());
    }

    private Invoice load(UUID tenantId, UUID id) {
        return invoices.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Invoice", id));
    }

    private static void checkVersion(Invoice invoice, long expected) {
        if (!Objects.equals(invoice.getVersion(), expected)) {
            throw new ConflictException("This invoice was changed by someone else. Reload and try again.");
        }
    }

    private LocalDate today() {
        return LocalDate.now(clock);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }
}
