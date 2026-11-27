package com.opspilot.customer.dto;

import java.util.UUID;

import com.opspilot.customer.Customer;
import com.opspilot.customer.CustomerType;

/** What a customer's own login sees about their account. No internal notes, no audit fields. */
public record PortalCustomerResponse(
        UUID id,
        CustomerType type,
        String name,
        String email,
        String phone,
        String addressLine1,
        String addressLine2,
        String city,
        String state,
        String postalCode,
        String countryCode,
        String taxId) {

    public static PortalCustomerResponse from(Customer c) {
        return new PortalCustomerResponse(c.getId(), c.getType(), c.getName(), c.getEmail(), c.getPhone(),
                c.getAddressLine1(), c.getAddressLine2(), c.getCity(), c.getState(), c.getPostalCode(),
                c.getCountryCode(), c.getTaxId());
    }
}
