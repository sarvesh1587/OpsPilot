package com.opspilot.auth.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Bodies of the password endpoints (API section 3a). Password policy everywhere: 12-128 characters. */
public final class PasswordRequests {

    private PasswordRequests() {
    }

    public record ResetRequest(@NotBlank @Size(max = 40) String organizationCode,
                               @NotBlank @Email @Size(max = 254) String email) {
    }

    public record ResetConfirm(@NotBlank @Size(max = 100) String token,
                               @NotBlank @Size(min = 12, max = 128) String password) {
        @Override
        public String toString() {
            return "ResetConfirm[token=***, password=***]";
        }
    }

    public record Change(@NotBlank @Size(max = 128) String currentPassword,
                         @NotBlank @Size(min = 12, max = 128) String newPassword) {
        @Override
        public String toString() {
            return "Change[currentPassword=***, newPassword=***]";
        }
    }
}
