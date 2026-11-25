package com.opspilot.billing;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.UuidGenerator;

/** Money received against an invoice. Append-only (@Immutable here, trigger in the database). */
@Getter
@Entity
@Immutable
@Table(name = "invoice_payments")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class InvoicePayment {

    @Id
    @UuidGenerator(style = UuidGenerator.Style.VERSION_7)
    private UUID id;

    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;

    @Column(name = "invoice_id", nullable = false)
    private UUID invoiceId;

    @Column(nullable = false, precision = 14, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentMethod method;

    @Column(length = 100)
    private String reference;

    @Column(name = "received_on", nullable = false)
    private LocalDate receivedOn;

    @Column(length = 500)
    private String note;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;

    @Column(name = "recorded_by", nullable = false)
    private UUID recordedBy;

    InvoicePayment(Invoice invoice, BigDecimal amount, PaymentMethod method, String reference, LocalDate receivedOn,
                   String note, Instant recordedAt, UUID recordedBy) {
        this.tenantId = invoice.getTenantId();
        this.invoiceId = invoice.getId();
        this.amount = amount;
        this.method = method;
        this.reference = reference;
        this.receivedOn = receivedOn;
        this.note = note;
        this.recordedAt = recordedAt;
        this.recordedBy = recordedBy;
    }
}
