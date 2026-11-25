package com.opspilot.billing;

import java.time.LocalDate;
import java.util.List;

import com.opspilot.billing.dto.InvoiceViews;
import com.opspilot.billing.dto.InvoiceViews.Ref;
import com.opspilot.customer.CustomerRef;
import com.opspilot.workorder.WorkOrderRef;

/** Entity -> response. The only place that decides which fields each audience sees. */
final class InvoiceMapper {

    private InvoiceMapper() {
    }

    static InvoiceViews.Summary summary(Invoice i, CustomerRef customer, WorkOrderRef workOrder, LocalDate today) {
        return new InvoiceViews.Summary(i.getId(), i.reference(), i.getStatus(), customerRef(customer),
                workOrderRef(workOrder), i.getCurrency(), i.getIssueDate(), i.getDueDate(), i.getTotal(),
                i.getAmountPaid(), i.balanceDue(), i.isOverdue(today), i.getVersion());
    }

    static InvoiceViews.Detail detail(Invoice i, List<InvoicePayment> payments, CustomerRef customer,
                                      WorkOrderRef workOrder, LocalDate today) {
        return new InvoiceViews.Detail(i.getId(), i.reference(), i.getStatus(), customerRef(customer),
                workOrderRef(workOrder), i.getCurrency(), i.getIssueDate(), i.getDueDate(), i.getSubtotal(),
                i.getTaxTotal(), i.getTotal(), i.getAmountPaid(), i.balanceDue(), i.isOverdue(today), i.getNotes(),
                lines(i), payments.stream().map(p -> new InvoiceViews.Payment(p.getId(), p.getAmount(), p.getMethod(),
                        p.getReference(), p.getReceivedOn(), p.getNote(), p.getRecordedAt(), p.getRecordedBy())).toList(),
                i.getIssuedAt(), i.getVoidReason(), i.getVoidedAt(), i.getCreatedAt(), i.getUpdatedAt(), i.getVersion());
    }

    static InvoiceViews.PortalSummary portalSummary(Invoice i, WorkOrderRef workOrder, LocalDate today) {
        return new InvoiceViews.PortalSummary(i.getId(), i.reference(), i.getStatus(),
                workOrder == null ? null : workOrder.reference(), i.getCurrency(), i.getIssueDate(), i.getDueDate(),
                i.getTotal(), i.getAmountPaid(), i.balanceDue(), i.isOverdue(today));
    }

    static InvoiceViews.PortalDetail portalDetail(Invoice i, List<InvoicePayment> payments, WorkOrderRef workOrder,
                                                  LocalDate today) {
        return new InvoiceViews.PortalDetail(i.getId(), i.reference(), i.getStatus(),
                workOrder == null ? null : workOrder.reference(), i.getCurrency(), i.getIssueDate(), i.getDueDate(),
                i.getSubtotal(), i.getTaxTotal(), i.getTotal(), i.getAmountPaid(), i.balanceDue(), i.isOverdue(today),
                i.getNotes(), lines(i), payments.stream().map(p -> new InvoiceViews.PortalPayment(p.getAmount(),
                        p.getMethod(), p.getReference(), p.getReceivedOn())).toList());
    }

    private static List<InvoiceViews.Line> lines(Invoice i) {
        return i.lines().stream().map(l -> new InvoiceViews.Line(l.getPosition(), l.getKind(), l.getItemId(),
                l.getDescription(), l.getQuantity(), l.getUnitPrice(), l.getTaxRate(), l.getLineSubtotal(),
                l.getLineTax())).toList();
    }

    private static Ref customerRef(CustomerRef c) {
        return c == null ? null : new Ref(c.id(), c.name());
    }

    private static Ref workOrderRef(WorkOrderRef w) {
        return w == null ? null : new Ref(w.id(), w.reference());
    }
}
