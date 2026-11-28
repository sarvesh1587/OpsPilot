package com.opspilot.contract;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** Requests and responses of the AMC contracts API (API section 20). */
public final class ContractDtos {

    private ContractDtos() {
    }

    public record CreateContract(
            @NotNull UUID customerId,
            @NotBlank @Size(max = 150) String title,
            @Size(max = 2000) String notes,
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotNull Integer intervalMonths,
            LocalDate firstVisitDate,
            UUID technicianId,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal contractValue,
            @NotNull @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO 4217 code such as INR") String currency,
            @Size(max = 20) List<@NotNull UUID> assetIds) {
    }

    public record UpdateContract(
            @NotBlank @Size(max = 150) String title,
            @Size(max = 2000) String notes,
            UUID technicianId,
            @DecimalMin("0.00") @Digits(integer = 12, fraction = 2) BigDecimal contractValue,
            @Size(max = 20) List<@NotNull UUID> assetIds,
            @NotNull @PositiveOrZero Long version) {
    }

    public record Cancel(@NotNull @PositiveOrZero Long version, @NotBlank @Size(max = 1000) String reason) {
    }

    public record VersionBody(@NotNull @PositiveOrZero Long version) {
    }

    public record Ref(UUID id, String name) {
    }

    public record VisitView(int visitNumber, LocalDate dueDate, Ref workOrder, String workOrderStatus) {
    }

    public record ContractView(UUID id, String reference, Ref customer, String title, String notes, LocalDate startDate,
                               LocalDate endDate, int intervalMonths, LocalDate firstVisitDate, LocalDate nextVisitDate,
                               Ref technician, BigDecimal contractValue, String currency, String status,
                               String cancelReason, List<Ref> assets, List<VisitView> visits, Instant createdAt,
                               long version) {
    }

    public record ContractSummary(UUID id, String reference, Ref customer, String title, String status,
                                  int intervalMonths, LocalDate nextVisitDate, LocalDate endDate, int visitsDone) {
    }
}
