package com.opspilot.quote;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Requests and responses of the quotes API (API section 19). */
public final class QuoteDtos {

    private QuoteDtos() {
    }

    public record LineInput(
            @NotBlank @Size(max = 300) String description,
            @NotNull @Positive @DecimalMax("1000000") @Digits(integer = 7, fraction = 3) BigDecimal quantity,
            @NotNull @DecimalMin("0.00") @Digits(integer = 10, fraction = 2) BigDecimal unitPrice,
            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxRate) {
    }

    /** Create (version ignored) or replace a draft (version required). */
    public record SaveQuote(
            @NotNull UUID customerId,
            UUID assetId,
            @NotBlank @Size(max = 150) String title,
            @Size(max = 2000) String notes,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as INR") String currency,
            @NotNull LocalDate validUntil,
            @NotEmpty @Size(max = 50) List<@Valid @NotNull LineInput> lines,
            @PositiveOrZero Long version) {
    }

    public record VersionBody(@NotNull @PositiveOrZero Long version) {
    }

    public record CreateJob(@NotNull @PositiveOrZero Long version, @Size(max = 10) List<UUID> technicianIds) {
    }

    public record Decline(@NotBlank @Size(max = 1000) String reason) {
    }

    public record Ref(UUID id, String name) {
    }

    public record LineView(int position, String description, BigDecimal quantity, BigDecimal unitPrice, BigDecimal taxRate,
                           BigDecimal lineSubtotal, BigDecimal lineTax) {
    }

    public record QuoteView(UUID id, String reference, Ref customer, Ref asset, String title, String notes, String status,
                            boolean expired, String currency, LocalDate validUntil, BigDecimal subtotal,
                            BigDecimal taxTotal, BigDecimal total, List<LineView> lines, Instant sentAt,
                            Instant decidedAt, String decidedByName, String declineReason, Ref workOrder,
                            Instant createdAt, long version) {
    }

    public record QuoteSummary(UUID id, String reference, Ref customer, String title, String status, boolean expired,
                               String currency, BigDecimal total, LocalDate validUntil, Instant createdAt) {
    }
}
