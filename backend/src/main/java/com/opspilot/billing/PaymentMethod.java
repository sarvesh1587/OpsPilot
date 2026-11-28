package com.opspilot.billing;

public enum PaymentMethod {
    CASH,
    BANK_TRANSFER,
    UPI,
    CARD,
    CHEQUE,
    OTHER,
    /** Paid by the customer through the portal (Razorpay), D-082 */
    ONLINE
}
