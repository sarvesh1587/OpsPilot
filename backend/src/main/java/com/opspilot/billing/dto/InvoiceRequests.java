package com.opspilot.billing.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.billing.LineKind;
import com.opspilot.billing.PaymentMethod;

/** Request bodies of the billing API (section 13). Amounts are computed by the server, never accepted from clients. */
public final class InvoiceRequests {

    private InvoiceRequests() {
    }

    public record Line(
            @NotNull LineKind kind,
            UUID itemId,
            @NotBlank @Size(max = 300) String description,
            @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3) BigDecimal quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxRate) {
    }

    public record Create(
            @NotNull UUID customerId,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as INR") String currency,
            @Size(max = 2000) String notes,
            @Valid @Size(max = 200) List<Line> lines) {
    }

    /** Draft from a COMPLETED job: its net parts become PART lines (taxed at partsTaxRate), plus any extra lines. */
    public record FromWorkOrder(
            @NotNull UUID workOrderId,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as INR") String currency,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal partsTaxRate,
            @Size(max = 2000) String notes,
            @Valid @Size(max = 200) List<Line> lines) {
    }

    public record UpdateDraft(
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as INR") String currency,
            @Size(max = 2000) String notes,
            @NotNull @Valid @Size(max = 200) List<Line> lines,
            @NotNull @PositiveOrZero Long version) {
    }

    public record Issue(@NotNull LocalDate issueDate, @NotNull LocalDate dueDate, @NotNull @PositiveOrZero Long version) {
    }

    public record VoidInvoice(@NotBlank @Size(max = 1000) String reason, @NotNull @PositiveOrZero Long version) {
    }

    public record Payment(
            @NotNull @Positive @Digits(integer = 12, fraction = 2) BigDecimal amount,
            @NotNull PaymentMethod method,
            @Size(max = 100) String reference,
            @NotNull LocalDate receivedOn,
            @Size(max = 500) String note) {
    }
}
