package com.opspilot.customer;

import java.util.UUID;

/** Contact details of a customer for staff working on its jobs. No internal notes. */
public record CustomerContact(UUID id, String name, String phone, String email, String addressLine1,
                              String addressLine2, String city, String state, String postalCode, String countryCode) {

    static CustomerContact from(Customer c) {
        return new CustomerContact(c.getId(), c.getName(), c.getPhone(), c.getEmail(), c.getAddressLine1(),
                c.getAddressLine2(), c.getCity(), c.getState(), c.getPostalCode(), c.getCountryCode());
    }
}
