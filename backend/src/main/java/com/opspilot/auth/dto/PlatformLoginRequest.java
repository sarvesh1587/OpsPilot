package com.opspilot.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** SUPER_ADMIN login: no organization. */
public record PlatformLoginRequest(
        @NotBlank @Email @Size(max = 254) String email,
        @NotBlank @Size(max = 128) String password) {

    @Override
    public String toString() {
        return "PlatformLoginRequest[email=" + email + ", password=***]";
    }
}
