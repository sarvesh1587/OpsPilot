package com.opspilot.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Tenant user login. Password has no format rules here: login only checks, it never sets a password. */
public record LoginRequest(
        @NotBlank @Size(max = 40) String organizationCode,
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 128) String password) {

    /** Never print the password, even by accident in a log statement. */
    @Override
    public String toString() {
        return "LoginRequest[organizationCode=" + organizationCode + ", email=" + email + ", password=***]";
    }
}
