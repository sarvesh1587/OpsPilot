package com.opspilot.billing.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.opspilot.billing.InvoiceStatus;
import com.opspilot.billing.LineKind;
import com.opspilot.billing.PaymentMethod;

/** Response shapes. Staff and customer get different records (D-033 style: no internal fields to customers). */
public final class InvoiceViews {

    private InvoiceViews() {
    }

    public record Ref(UUID id, String name) {
    }

    public record Line(int position, LineKind kind, UUID itemId, String description, BigDecimal quantity,
                       BigDecimal unitPrice, BigDecimal taxRate, BigDecimal lineSubtotal, BigDecimal lineTax) {
    }

    public record Payment(UUID id, BigDecimal amount, PaymentMethod method, String reference, LocalDate receivedOn,
                          String note, Instant recordedAt, UUID recordedBy) {
    }

    public record Summary(UUID id, String number, InvoiceStatus status, Ref customer, Ref workOrder, String currency,
                          LocalDate issueDate, LocalDate dueDate, BigDecimal total, BigDecimal amountPaid,
                          BigDecimal balanceDue, boolean overdue, long version) {
    }

    public record Detail(UUID id, String number, InvoiceStatus status, Ref customer, Ref workOrder, String currency,
                         LocalDate issueDate, LocalDate dueDate, BigDecimal subtotal, BigDecimal taxTotal,
                         BigDecimal total, BigDecimal amountPaid, BigDecimal balanceDue, boolean overdue, String notes,
                         List<Line> lines, List<Payment> payments, Instant issuedAt, String voidReason,
                         Instant voidedAt, Instant createdAt, Instant updatedAt, long version) {
    }

    public record PortalPayment(BigDecimal amount, PaymentMethod method, String reference, LocalDate receivedOn) {
    }

    public record PortalSummary(UUID id, String number, InvoiceStatus status, String workOrderReference,
                                String currency, LocalDate issueDate, LocalDate dueDate, BigDecimal total,
                                BigDecimal amountPaid, BigDecimal balanceDue, boolean overdue) {
    }

    public record PortalDetail(UUID id, String number, InvoiceStatus status, String workOrderReference,
                               String currency, LocalDate issueDate, LocalDate dueDate, BigDecimal subtotal,
                               BigDecimal taxTotal, BigDecimal total, BigDecimal amountPaid, BigDecimal balanceDue,
                               boolean overdue, String notes, List<Line> lines, List<PortalPayment> payments) {
    }
}
