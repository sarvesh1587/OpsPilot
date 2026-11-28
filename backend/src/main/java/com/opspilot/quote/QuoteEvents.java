package com.opspilot.quote;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** Facts other modules (notifications) react to. Published inside the transaction that made them true. */
public final class QuoteEvents {

    private QuoteEvents() {
    }

    public record Sent(UUID tenantId, UUID quoteId, String reference, String title, UUID customerId, String currency,
                       BigDecimal total, LocalDate validUntil) {
    }

    public record Decided(UUID tenantId, UUID quoteId, String reference, String title, String customerName,
                          boolean approved, String reason) {
    }
}
