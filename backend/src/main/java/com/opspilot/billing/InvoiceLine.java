package com.opspilot.billing;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UuidGenerator;

/** One line of an invoice. Part of the Invoice aggregate; values are a snapshot (price changes later don't touch it). */
@Getter
@Entity
@Table(name = "invoice_lines")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InvoiceLine {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false, updatable = false)
    private UUID tenantId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "invoice_id", nullable = false, updatable = false)
    private Invoice invoice;

    @Column(nullable = false)
    private int position;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private LineKind kind;

    @Column(name = "item_id")
    private UUID itemId;

    @Column(nullable = false, length = 300)
    private String description;

    @Column(nullable = false, precision = 14, scale = 3)
    private BigDecimal quantity;

    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "tax_rate", nullable = false, precision = 5, scale = 2)
    private BigDecimal taxRate;

    @Column(name = "line_subtotal", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineSubtotal;

    @Column(name = "line_tax", nullable = false, precision = 14, scale = 2)
    private BigDecimal lineTax;

    /** What callers pass in; amounts are always computed here, never taken from the client. */
    public record Input(LineKind kind, UUID itemId, String description, BigDecimal quantity, BigDecimal unitPrice,
                        BigDecimal taxRate) {
    }

    InvoiceLine(Invoice invoice, int position, Input in) {
        this.tenantId = invoice.getTenantId();
        this.invoice = invoice;
        this.position = position;
        this.kind = in.kind();
        this.itemId = in.itemId();
        this.description = in.description().trim();
        this.quantity = in.quantity();
        this.unitPrice = in.unitPrice();
        this.taxRate = in.taxRate() == null ? BigDecimal.ZERO : in.taxRate();
        this.lineSubtotal = Money.lineSubtotal(quantity, unitPrice);
        this.lineTax = Money.lineTax(lineSubtotal, taxRate);
    }
}
