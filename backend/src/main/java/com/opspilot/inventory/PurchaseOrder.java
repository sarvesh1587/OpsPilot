package com.opspilot.inventory;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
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

/** Purchase order aggregate: lines, totals and the status rules live here (D-071). */
@Getter
@Entity
@Table(name = "purchase_orders")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrder extends BaseEntity {

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @Column(nullable = false, updatable = false)
    private long number;

    @Column(name = "supplier_id", nullable = false)
    private UUID supplierId;

    @Column(name = "warehouse_id", nullable = false)
    private UUID warehouseId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PurchaseOrderStatus status;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(name = "expected_on")
    private LocalDate expectedOn;

    @Column(length = 2000)
    private String notes;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal total;

    @Column(name = "ordered_at")
    private Instant orderedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @OneToMany(mappedBy = "purchaseOrder", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    public record LineInput(UUID itemId, BigDecimal quantity, BigDecimal unitCost) {
    }

    public static PurchaseOrder draft(UUID tenantId, long number, UUID supplierId, UUID warehouseId, String currency,
                                      LocalDate expectedOn, String notes, List<LineInput> lines) {
        PurchaseOrder po = new PurchaseOrder();
        po.tenantId = Objects.requireNonNull(tenantId);
        po.number = number;
        po.status = PurchaseOrderStatus.DRAFT;
        po.total = BigDecimal.ZERO;
        po.edit(supplierId, warehouseId, currency, expectedOn, notes, lines);
        return po;
    }

    public void edit(UUID supplierId, UUID warehouseId, String currency, LocalDate expectedOn, String notes,
                     List<LineInput> newLines) {
        requireStatus(PurchaseOrderStatus.DRAFT, "edited");
        if (newLines.isEmpty()) {
            throw new BusinessRuleViolationException("A purchase order needs at least one line");
        }
        if (newLines.stream().map(LineInput::itemId).distinct().count() != newLines.size()) {
            throw new BusinessRuleViolationException("Each item can appear only once on a purchase order");
        }
        this.supplierId = Objects.requireNonNull(supplierId);
        this.warehouseId = Objects.requireNonNull(warehouseId);
        this.currency = currency;
        this.expectedOn = expectedOn;
        this.notes = notes == null || notes.isBlank() ? null : notes.trim();
        lines.clear();
        int pos = 1;
        for (LineInput in : newLines) {
            lines.add(new PurchaseOrderLine(this, pos++, in.itemId(), in.quantity(), in.unitCost()));
        }
        this.total = lines.stream().map(PurchaseOrderLine::getLineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** Sent to the supplier: from now on the lines are what was agreed and can't change. */
    public void markOrdered(Instant at) {
        requireStatus(PurchaseOrderStatus.DRAFT, "ordered");
        this.status = PurchaseOrderStatus.ORDERED;
        this.orderedAt = at;
    }

    public void cancel(Instant at) {
        if (status != PurchaseOrderStatus.DRAFT && status != PurchaseOrderStatus.ORDERED) {
            throw new BusinessRuleViolationException("Only DRAFT or ORDERED purchase orders can be cancelled; "
                    + reference() + " is " + status);
        }
        this.status = PurchaseOrderStatus.CANCELLED;
        this.cancelledAt = at;
    }

    /** Records goods arriving for one line. The caller moves the stock through the ledger in the same transaction. */
    public PurchaseOrderLine receive(UUID lineId, BigDecimal quantity) {
        if (!status.isOpen()) {
            throw new BusinessRuleViolationException("Goods can only be received on an ORDERED purchase order; "
                    + reference() + " is " + status);
        }
        PurchaseOrderLine line = lines.stream().filter(l -> l.getId().equals(lineId)).findFirst()
                .orElseThrow(() -> new BusinessRuleViolationException("Line " + lineId + " is not on " + reference()));
        if (quantity.compareTo(line.remaining()) > 0) {
            throw new BusinessRuleViolationException("Only " + line.remaining().stripTrailingZeros().toPlainString()
                    + " still to receive on this line, not " + quantity.stripTrailingZeros().toPlainString());
        }
        line.receive(quantity);
        boolean all = lines.stream().allMatch(l -> l.remaining().signum() == 0);
        this.status = all ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED;
        return line;
    }

    public String reference() {
        return "PO-%06d".formatted(number);
    }

    private void requireStatus(PurchaseOrderStatus expected, String action) {
        if (status != null && status != expected) {
            throw new BusinessRuleViolationException("Only " + expected + " purchase orders can be " + action + "; "
                    + reference() + " is " + status);
        }
    }
}
