package com.opspilot.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import com.opspilot.customer.Customer;
import com.opspilot.customer.CustomerType;

/** Create a customer. No tenantId field on purpose: the organization always comes from the caller's token. */
public record CustomerRequest(
        @NotNull CustomerType type,
        @NotBlank @Size(max = 150) String name,
        @Email @Size(max = 254) String email,
        @Size(max = 30) String phone,
        @Size(max = 200) String addressLine1,
        @Size(max = 200) String addressLine2,
        @Size(max = 100) String city,
        @Size(max = 100) String state,
        @Size(max = 20) String postalCode,
        @Pattern(regexp = "^[A-Za-z]{2}$", message = "must be a 2-letter ISO country code, e.g. IN") String countryCode,
        @Size(max = 2000) String notes,
        @Size(max = 30) String taxId) {

    public Customer.Details toDetails() {
        return new Customer.Details(type, name, email, phone, addressLine1, addressLine2, city, state, postalCode,
                countryCode, notes, taxId);
    }
}
