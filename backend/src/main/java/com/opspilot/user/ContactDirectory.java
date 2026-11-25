package com.opspilot.user;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Public API for the notification module: who can be contacted. Only ACTIVE users are returned, so disabled and
 * not-yet-registered (INVITED) people never get notifications or emails.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class ContactDirectory {

    private static final Set<UserRole> OFFICE = Set.of(UserRole.ADMIN, UserRole.MANAGER);

    private final TenantUserRepository users;

    ContactDirectory(TenantUserRepository users) {
        this.users = users;
    }

    public record Contact(UUID id, String email, String fullName) {
    }

    public List<Contact> active(UUID tenantId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return users.findByTenantIdAndStatusAndIdIn(tenantId, UserStatus.ACTIVE, Set.copyOf(userIds)).stream()
                .map(ContactDirectory::contact).toList();
    }

    /** ADMINs and MANAGERs of the organization (e.g. for low-stock alerts). */
    public List<Contact> activeOffice(UUID tenantId) {
        return users.findByTenantIdAndStatusAndRoleIn(tenantId, UserStatus.ACTIVE, OFFICE).stream()
                .map(ContactDirectory::contact).toList();
    }

    private static Contact contact(User u) {
        return new Contact(u.getId(), u.getEmail(), u.getFullName());
    }
}
