package com.opspilot.billing;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.billing.dto.InvoiceViews;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.customer.CustomerDirectory;
import com.opspilot.workorder.WorkOrderDirectory;
import com.opspilot.workorder.WorkOrderRef;

/** CUSTOMER logins: their own customer's invoices, never drafts (D-039). */
@Service
public class PortalInvoiceService {

    private static final Set<String> SORTABLE = Set.of("issueDate", "dueDate", "number", "total", "status");

    private final InvoiceRepository invoices;
    private final InvoicePaymentRepository payments;
    private final CustomerDirectory customers;
    private final WorkOrderDirectory workOrders;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public PortalInvoiceService(InvoiceRepository invoices, InvoicePaymentRepository payments,
                                CustomerDirectory customers, WorkOrderDirectory workOrders,
                                CurrentUserProvider currentUserProvider, Clock clock) {
        this.invoices = invoices;
        this.payments = payments;
        this.customers = customers;
        this.workOrders = workOrders;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceViews.PortalSummary> list(InvoiceStatus status, Pageable requested) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        UUID customerId = myCustomer(tenantId, me);
        Pageable pageable = Pageables.restrict(requested, SORTABLE, Sort.by(Sort.Direction.DESC, "issueDate"));
        Page<Invoice> page = invoices.forCustomer(tenantId, customerId, status, pageable);
        Map<UUID, WorkOrderRef> jobs = workOrders.findAll(tenantId,
                page.getContent().stream().map(Invoice::getWorkOrderId).filter(Objects::nonNull).distinct().toList());
        LocalDate today = LocalDate.now(clock);
        return PageResponse.of(page, i -> InvoiceMapper.portalSummary(i,
                i.getWorkOrderId() == null ? null : jobs.get(i.getWorkOrderId()), today));
    }

    @Transactional(readOnly = true)
    public InvoiceViews.PortalDetail get(UUID id) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Invoice i = invoices.findForCustomer(id, tenantId, myCustomer(tenantId, me))
                .orElseThrow(() -> new ResourceNotFoundException("Invoice", id));
        WorkOrderRef job = i.getWorkOrderId() == null ? null : workOrders.require(tenantId, i.getWorkOrderId());
        return InvoiceMapper.portalDetail(i, payments.findByTenantIdAndInvoiceIdOrderByRecordedAtAsc(tenantId, i.getId()),
                job, LocalDate.now(clock));
    }

    private UUID myCustomer(UUID tenantId, CurrentUser me) {
        return customers.customerIdOfLogin(tenantId, me.userId())
                .orElseThrow(() -> new ResourceNotFoundException("Customer", me.userId()));
    }
}
