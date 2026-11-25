package com.opspilot.user.dto;

import java.time.Instant;
import java.util.UUID;

import com.opspilot.user.User;
import com.opspilot.user.UserRole;
import com.opspilot.user.UserStatus;

/** Employee as seen by ADMIN/MANAGER of the same organization. No passwordHash, no tenantId (implicit). */
public record EmployeeResponse(
        UUID id,
        String fullName,
        String email,
        String phone,
        UserRole role,
        UserStatus status,
        Instant lastLoginAt,
        Instant createdAt,
        long version) {

    public static EmployeeResponse from(User user) {
        return new EmployeeResponse(user.getId(), user.getFullName(), user.getEmail(), user.getPhone(),
                user.getRole(), user.getStatus(), user.getLastLoginAt(), user.getCreatedAt(), user.getVersion());
    }
}
