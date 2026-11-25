package com.opspilot.billing;

/** DRAFT -> ISSUED -> PARTIALLY_PAID -> PAID; DRAFT or ISSUED (nothing paid) -> VOID. */
public enum InvoiceStatus {
    DRAFT,
    ISSUED,
    PARTIALLY_PAID,
    PAID,
    VOID;

    public boolean acceptsPayments() {
        return this == ISSUED || this == PARTIALLY_PAID;
    }
}
