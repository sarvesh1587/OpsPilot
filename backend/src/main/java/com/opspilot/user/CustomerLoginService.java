package com.opspilot.user;

import java.time.Clock;
import java.util.Collection;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;

/**
 * Public API of the user module for CUSTOMER-role logins. The customer module decides WHICH customer a login
 * belongs to (and checks that link); this service owns the User rows themselves.
 *
 * Every method takes the tenantId explicitly (callers pass the one from the JWT) and only ever touches users with
 * role CUSTOMER, so it can't be used to disable an employee. MANDATORY propagation: always part of the customer
 * module's transaction, so "create login + link it to the customer" is all-or-nothing.
 */
@Service
@Transactional(propagation = Propagation.MANDATORY)
public class CustomerLoginService {

    private final TenantUserRepository users;
    private final UserInvitationService invitations;
    private final UserInvitationRepository invitationRepository;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public CustomerLoginService(TenantUserRepository users, UserInvitationService invitations,
                                UserInvitationRepository invitationRepository, ApplicationEventPublisher events,
                                Clock clock) {
        this.users = users;
        this.invitations = invitations;
        this.invitationRepository = invitationRepository;
        this.events = events;
        this.clock = clock;
    }

    public UserInvitationService.InvitationResult invite(UUID tenantId, String email, String fullName, String phone) {
        UserInvitationService.InvitationResult result =
                invitations.inviteTenantUser(tenantId, email, fullName, UserRole.CUSTOMER);
        load(tenantId, result.userId()).updateProfile(fullName, phone);
        return result;
    }

    @Transactional(propagation = Propagation.MANDATORY, readOnly = true)
    public List<LoginAccount> find(UUID tenantId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        return users.findByTenantIdAndRoleAndIdIn(tenantId, UserRole.CUSTOMER, userIds).stream()
                .map(LoginAccount::from)
                .toList();
    }

    public LoginAccount get(UUID tenantId, UUID userId) {
        return LoginAccount.from(load(tenantId, userId));
    }

    public LoginAccount disable(UUID tenantId, UUID userId, long version) {
        User user = load(tenantId, userId);
        checkVersion(user, version);
        if (!user.isActive()) {
            throw new BusinessRuleViolationException("Only ACTIVE logins can be disabled");
        }
        disableAndRevoke(tenantId, user);
        return LoginAccount.from(users.saveAndFlush(user));
    }

    public LoginAccount enable(UUID tenantId, UUID userId, long version) {
        User user = load(tenantId, userId);
        checkVersion(user, version);
        if (user.getStatus() != UserStatus.DISABLED) {
            throw new BusinessRuleViolationException("Only DISABLED logins can be enabled");
        }
        user.enable();
        return LoginAccount.from(users.saveAndFlush(user));
    }

    public UserInvitationService.InvitationResult resendInvitation(UUID tenantId, UUID userId) {
        User user = load(tenantId, userId);
        if (!user.isInvited()) {
            throw new BusinessRuleViolationException("This login has already accepted its invitation");
        }
        return invitations.reissue(user);
    }

    /**
     * Customer deactivated: nobody may log in for it any more. ACTIVE logins are disabled (sessions revoked),
     * INVITED logins keep their status but every open link is revoked, so they can't finish signing up.
     */
    public void lockOut(UUID tenantId, Collection<UUID> userIds) {
        if (userIds.isEmpty()) {
            return;
        }
        for (User user : users.findByTenantIdAndRoleAndIdIn(tenantId, UserRole.CUSTOMER, userIds)) {
            if (user.isActive()) {
                disableAndRevoke(tenantId, user);
            } else if (user.isInvited()) {
                invitationRepository.revokeOpenInvitations(tenantId, user.getId(), clock.instant());
            }
        }
    }

    private void disableAndRevoke(UUID tenantId, User user) {
        user.disable();
        events.publishEvent(new UserDeactivatedEvent(user.getId(), tenantId));
    }

    private User load(UUID tenantId, UUID userId) {
        return users.findByIdAndTenantId(userId, tenantId)
                .filter(user -> user.getRole() == UserRole.CUSTOMER)
                .orElseThrow(() -> new ResourceNotFoundException("Customer login", userId));
    }

    private static void checkVersion(User user, long expectedVersion) {
        if (!Objects.equals(user.getVersion(), expectedVersion)) {
            throw new ConflictException("This login was modified by someone else. Reload and try again.");
        }
    }
}
