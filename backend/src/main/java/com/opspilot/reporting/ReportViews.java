package com.opspilot.reporting;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Report shapes (API section 15). Every number is computed from the organization's own rows at request time. */
public final class ReportViews {

    private ReportViews() {
    }

    public record Period(LocalDate from, LocalDate to, String timeZone) {
    }

    public record ServiceRequestStats(long received, long approved, long rejected, BigDecimal avgHoursToReview) {
    }

    public record WorkOrderStats(long created, long completed, long cancelledNow, long openNow, long inProgressNow,
                                 BigDecimal avgHoursOnSite, BigDecimal avgHoursCreatedToCompleted) {
    }

    public record Operations(Period period, ServiceRequestStats serviceRequests, WorkOrderStats workOrders) {
    }

    public record TechnicianRow(UUID id, String name, String status, long jobsCompleted, BigDecimal avgHoursOnSite,
                                long declined, long activeJobsNow) {
    }

    public record Technicians(Period period, List<TechnicianRow> technicians) {
    }

    public record Month(String month, BigDecimal invoiced, BigDecimal collected) {
    }

    public record CurrencyRevenue(String currency, long invoicesIssued, BigDecimal invoiced, BigDecimal tax,
                                  BigDecimal collected, List<Month> months) {
    }

    public record Revenue(Period period, List<CurrencyRevenue> currencies) {
    }

    public record Aging(String currency, long invoices, BigDecimal outstanding, BigDecimal notDue, BigDecimal days1To30,
                        BigDecimal days31To60, BigDecimal days61To90, BigDecimal over90) {
    }

    public record Receivables(LocalDate asOf, String timeZone, List<Aging> currencies) {
    }

    public record WarehouseValue(UUID id, String code, String name, BigDecimal stockValue) {
    }

    public record PartUsage(UUID itemId, String sku, String name, String unit, BigDecimal quantityUsed,
                            BigDecimal valueAtCurrentPrice) {
    }

    public record Inventory(Period period, List<WarehouseValue> warehouses, List<PartUsage> mostUsedParts) {
    }
}
