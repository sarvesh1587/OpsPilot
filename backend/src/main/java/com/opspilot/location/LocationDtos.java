package com.opspilot.location;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/** Map and location payloads (D-081). Section 22 of API_DOCUMENTATION.md. */
public final class LocationDtos {

    private LocationDtos() {
    }

    /** Sent by the technician's phone. The server stamps the time itself; the phone's clock is not trusted. */
    public record Position(
            @NotNull @DecimalMin("-90") @DecimalMax("90") BigDecimal latitude,
            @NotNull @DecimalMin("-180") @DecimalMax("180") BigDecimal longitude,
            @Min(0) @Max(100_000) Integer accuracyMeters) {
    }

    public record SharingState(boolean sharing, Instant recordedAt) {
    }

    public record Ref(UUID id, String name) {
    }

    /** A customer site; latitude/longitude are null until the office pins it. */
    public record Site(UUID id, String name, String address, String phone, BigDecimal latitude, BigDecimal longitude) {
    }

    public record Stop(UUID workOrderId, String reference, String title, String status, String priority,
                       Instant scheduledStart, Instant scheduledEnd, Site customer, List<Ref> technicians) {
    }

    public record TechnicianPosition(UUID id, String name, BigDecimal latitude, BigDecimal longitude,
                                     Integer accuracyMeters, Instant recordedAt) {
    }

    public record DayMap(LocalDate date, String timeZone, List<Stop> jobs, List<TechnicianPosition> technicians) {
    }

    public record Route(LocalDate date, String timeZone, List<Stop> stops) {
    }
}
