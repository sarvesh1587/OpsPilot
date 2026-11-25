package com.opspilot.customer;

/** INACTIVE customers stay in the database (history, invoices) but nobody can log in for them. */
public enum CustomerStatus {
    ACTIVE,
    INACTIVE
}
