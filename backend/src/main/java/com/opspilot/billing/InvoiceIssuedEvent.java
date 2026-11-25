package com.opspilot.billing;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record InvoiceIssuedEvent(UUID tenantId, UUID invoiceId, String number, UUID customerId, String currency,
                                 BigDecimal total, LocalDate dueDate) {
}
