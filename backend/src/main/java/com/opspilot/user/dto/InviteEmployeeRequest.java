package com.opspilot.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import com.opspilot.user.UserRole;

/** role must be ADMIN, MANAGER or TECHNICIAN (checked in the service; CUSTOMER logins come from the customer module). */
public record InviteEmployeeRequest(
        @NotBlank @Size(max = 150) String fullName,
        @NotBlank @Email @Size(max = 254) String email,
        @Size(max = 30) String phone,
        @NotNull UserRole role) {
}
