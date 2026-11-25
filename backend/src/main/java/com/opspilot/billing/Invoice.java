package com.opspilot.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.persistence.BaseEntity;

/**
 * Invoice aggregate: lines and money rules live here. A DRAFT is freely editable and has no number; ISSUED is final
 * (only payments or VOID change it). Every rule is also a CHECK constraint in V11, so a bug can't store a wrong state.
 */
@Getter
@Entity
@Table(name = "invoices")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Invoice extends BaseEntity {

    public static final int MAX_LINES = 200;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(name = "number")
    private Long number;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private UUID customerId;

    @Column(name = "work_order_id", updatable = false)
    private UUID workOrderId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvoiceStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "issue_date")
    private LocalDate issueDate;

    @Column(name = "due_date")
    private LocalDate dueDate;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal subtotal;

    @Column(name = "tax_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal taxTotal;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal total;

    @Column(name = "amount_paid", nullable = false, precision = 14, scale = 2)
    private BigDecimal amountPaid;

    @Column(length = 2000)
    private String notes;

    @Column(name = "issued_at")
    private Instant issuedAt;

    @Column(name = "issued_by")
    private UUID issuedBy;

    @Column(name = "void_reason", length = 1000)
    private String voidReason;

    @Column(name = "voided_at")
    private Instant voidedAt;

    @Column(name = "voided_by")
    private UUID voidedBy;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<InvoiceLine> lines = new ArrayList<>();

    public static Invoice draft(UUID tenantId, UUID customerId, UUID workOrderId, String currency, String notes) {
        Invoice i = new Invoice();
        i.tenantId = Objects.requireNonNull(tenantId);
        i.customerId = Objects.requireNonNull(customerId);
        i.workOrderId = workOrderId;
        i.status = InvoiceStatus.DRAFT;
        i.currency = currency;
        i.notes = notes;
        i.subtotal = Money.ZERO;
        i.taxTotal = Money.ZERO;
        i.total = Money.ZERO;
        i.amountPaid = Money.ZERO;
        return i;
    }

    public String reference() {
        return number == null ? null : "INV-%06d".formatted(number);
    }

    public List<InvoiceLine> lines() {
        return Collections.unmodifiableList(lines);
    }

    public BigDecimal balanceDue() {
        return status == InvoiceStatus.VOID ? Money.ZERO : total.subtract(amountPaid);
    }

    public boolean isOverdue(LocalDate today) {
        return status.acceptsPayments() && dueDate != null && dueDate.isBefore(today);
    }

    /** Replaces the editable parts of a draft. Totals are recomputed from the lines. */
    public void editDraft(String currency, String notes, List<InvoiceLine.Input> newLines) {
        requireDraft("edited");
        if (newLines.size() > MAX_LINES) {
            throw new BusinessRuleViolationException("An invoice can have at most " + MAX_LINES + " lines");
        }
        this.currency = currency;
        this.notes = notes;
        lines.clear();
        int position = 1;
        for (InvoiceLine.Input in : newLines) {
            lines.add(new InvoiceLine(this, position++, in));
        }
        subtotal = lines.stream().map(InvoiceLine::getLineSubtotal).reduce(Money.ZERO, BigDecimal::add);
        taxTotal = lines.stream().map(InvoiceLine::getLineTax).reduce(Money.ZERO, BigDecimal::add);
        total = subtotal.add(taxTotal);
    }

    public void issue(long number, LocalDate issueDate, LocalDate dueDate, UUID by, Instant at) {
        requireDraft("issued");
        if (lines.isEmpty()) {
            throw new BusinessRuleViolationException("Add at least one line before issuing");
        }
        if (total.signum() <= 0) {
            throw new BusinessRuleViolationException("An invoice total must be more than zero");
        }
        if (dueDate.isBefore(issueDate)) {
            throw new BusinessRuleViolationException("The due date can't be before the issue date");
        }
        this.number = number;
        this.issueDate = issueDate;
        this.dueDate = dueDate;
        this.issuedBy = by;
        this.issuedAt = at;
        this.status = InvoiceStatus.ISSUED;
    }

    void recordPayment(BigDecimal amount) {
        if (!status.acceptsPayments()) {
            throw new BusinessRuleViolationException("Payments can only be recorded on ISSUED or PARTIALLY_PAID invoices; "
                    + describe() + " is " + status);
        }
        BigDecimal balance = balanceDue();
        if (amount.compareTo(balance) > 0) {
            throw new BusinessRuleViolationException("Payment " + amount.toPlainString() + " is more than the balance due "
                    + balance.toPlainString());
        }
        amountPaid = amountPaid.add(amount);
        status = amountPaid.compareTo(total) == 0 ? InvoiceStatus.PAID : InvoiceStatus.PARTIALLY_PAID;
    }

    public void voidInvoice(String reason, UUID by, Instant at) {
        if (status == InvoiceStatus.VOID) {
            throw new BusinessRuleViolationException(describe() + " is already VOID");
        }
        if (amountPaid.signum() > 0) {
            throw new BusinessRuleViolationException(describe() + " has payments and can't be voided");
        }
        this.status = InvoiceStatus.VOID;
        this.voidReason = reason;
        this.voidedBy = by;
        this.voidedAt = at;
    }

    private void requireDraft(String action) {
        if (status != InvoiceStatus.DRAFT) {
            throw new BusinessRuleViolationException("Only DRAFT invoices can be " + action + "; " + describe() + " is "
                    + status);
        }
    }

    private String describe() {
        return number == null ? "this draft" : reference();
    }
}
