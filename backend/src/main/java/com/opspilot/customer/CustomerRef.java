package com.opspilot.customer;

import java.util.UUID;

/** Minimal read-only view of a customer for other modules (assets, later service requests and invoices). */
public record CustomerRef(UUID id, String name, CustomerStatus status) {

    public boolean isActive() {
        return status == CustomerStatus.ACTIVE;
    }

    static CustomerRef from(Customer customer) {
        return new CustomerRef(customer.getId(), customer.getName(), customer.getStatus());
    }
}
