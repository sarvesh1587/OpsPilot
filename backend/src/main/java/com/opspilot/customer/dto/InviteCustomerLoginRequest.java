package com.opspilot.customer.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** A person who will log in for this customer (role CUSTOMER is implied; it can't be chosen). */
public record InviteCustomerLoginRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 254) String email,
        @Size(max = 30) String phone) {
}
