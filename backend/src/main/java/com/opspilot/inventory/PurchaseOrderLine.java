package com.opspilot.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UuidGenerator;

/** One item on a purchase order. Part of the PurchaseOrder aggregate. */
@Getter
@Entity
@Table(name = "purchase_order_lines")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PurchaseOrderLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "purchase_order_id", nullable = false, updatable = false)
    private PurchaseOrder purchaseOrder;

    @Column(nullable = false)
    private int position;

    @Column(name = "item_id", nullable = false)
    private UUID itemId;

    @Column(name = "quantity_ordered", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantityOrdered;

    @Column(name = "quantity_received", nullable = false, precision = 14, scale = 3)
    private BigDecimal quantityReceived;

    @Column(name = "unit_cost", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitCost;

    @Column(name = "line_total", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineTotal;

    PurchaseOrderLine(PurchaseOrder po, int position, UUID itemId, BigDecimal quantity, BigDecimal unitCost) {
        this.tenantId = po.getTenantId();
        this.purchaseOrder = po;
        this.position = position;
        this.itemId = itemId;
        this.quantityOrdered = quantity;
        this.quantityReceived = BigDecimal.ZERO;
        this.unitCost = unitCost;
        this.lineTotal = quantity.multiply(unitCost).setScale(2, RoundingMode.HALF_UP);
    }

    public BigDecimal remaining() {
        return quantityOrdered.subtract(quantityReceived);
    }

    void receive(BigDecimal quantity) {
        this.quantityReceived = quantityReceived.add(quantity);
    }
}
