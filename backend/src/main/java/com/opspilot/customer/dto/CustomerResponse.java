package com.opspilot.customer.dto;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.customer.Customer;
import com.opspilot.customer.CustomerStatus;
import com.opspilot.customer.CustomerType;

public record CustomerResponse(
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
        String notes,
        String taxId,
        CustomerStatus status,
        Instant createdAt,
        Instant updatedAt,
        long version,
        java.math.BigDecimal latitude,
        java.math.BigDecimal longitude) {

    public static CustomerResponse from(Customer c) {
        return new CustomerResponse(c.getId(), c.getType(), c.getName(), c.getEmail(), c.getPhone(),
                c.getAddressLine1(), c.getAddressLine2(), c.getCity(), c.getState(), c.getPostalCode(),
                c.getCountryCode(), c.getNotes(), c.getTaxId(), c.getStatus(), c.getCreatedAt(), c.getUpdatedAt(), c.getVersion(),
                c.getLatitude(), c.getLongitude());
    }
}
