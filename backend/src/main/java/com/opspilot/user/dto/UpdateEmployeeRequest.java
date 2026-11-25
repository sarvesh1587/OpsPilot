package com.opspilot.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import com.opspilot.user.UserRole;

/** Full replacement of the editable fields. Email is NOT editable: it is the login identity (change = new invitation). */
public record UpdateEmployeeRequest(
        @NotBlank @Size(max = 150) String fullName,
        @Size(max = 30) String phone,
        @NotNull UserRole role,
        @NotNull @PositiveOrZero Long version) {
}
