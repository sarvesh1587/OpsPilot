package com.opspilot.user;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ErrorCode;
import com.opspilot.common.exception.OpsPilotException;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.SecureTokens;

/**
 * Public API of the user module for invitation-based onboarding (D-022).
 * Used now for a new organization's first ADMIN; later for employees (Milestone 4) and customer logins (Milestone 5).
 */
@Service
public class UserInvitationService {

    private final UserRepository userRepository;
    private final UserInvitationRepository invitationRepository;
    private final PasswordEncoder passwordEncoder;
    private final InvitationProperties properties;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;
    private final org.springframework.context.ApplicationEventPublisher events;

    public UserInvitationService(UserRepository userRepository, UserInvitationRepository invitationRepository,
                                 PasswordEncoder passwordEncoder, InvitationProperties properties,
                                 CurrentUserProvider currentUserProvider, Clock clock,
                                 org.springframework.context.ApplicationEventPublisher events) {
        this.userRepository = userRepository;
        this.invitationRepository = invitationRepository;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
        this.events = events;
    }

    /**
     * Creates an INVITED user plus a one-time link. MANDATORY propagation: must be called inside the caller's
     * transaction (e.g. "create organization"), so the tenant, the user and the invitation are saved all
     * together or not at all.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public InvitationResult inviteTenantUser(UUID tenantId, String email, String fullName, UserRole role) {
        String normalizedEmail = User.normalizeEmail(email);
        if (userRepository.existsByTenantIdAndEmail(tenantId, normalizedEmail)) {
            throw new ConflictException("A user with email '" + normalizedEmail + "' already exists in this organization");
        }
        User user = userRepository.save(User.createInvitedTenantUser(tenantId, normalizedEmail, fullName, role));
        return announced(issueLink(user), user);
    }

    /**
     * New link for a user who is still INVITED (e.g. the first one expired). Older unused links are revoked,
     * so only the newest link works. The caller has already loaded the user with a tenant-scoped query.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public InvitationResult reissue(User invitedUser) {
        if (!invitedUser.isInvited()) {
            throw new IllegalStateException("User is not in INVITED status");
        }
        invitationRepository.revokeOpenInvitations(invitedUser.getTenantId(), invitedUser.getId(), clock.instant());
        return announced(issueLink(invitedUser), invitedUser);
    }

    /** Tells the notification module to email the person (D-057). The event carries no token. */
    private InvitationResult announced(InvitationResult result, User user) {
        events.publishEvent(new InvitationIssuedEvent(user.getTenantId(), user.getId(), user.getEmail(),
                user.getFullName(), result.expiresAt()));
        return result;
    }

    /**
     * For the email worker: a NEW one-time link for a person who is still INVITED, created at send time so the raw
     * token is never stored (D-057). The admin's link from the API response keeps working too; whichever is used
     * first activates the account, after which every other link is refused (the user is no longer INVITED).
     *
     * @return empty when the person is not (or no longer) INVITED: the email should then be cancelled
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public java.util.Optional<String> issueLinkForEmail(UUID tenantId, UUID userId) {
        return userRepository.findByIdAndTenantId(userId, tenantId)
                .filter(User::isInvited)
                .map(user -> issueLink(user).setupUrl());
    }

    private InvitationResult issueLink(User user) {
        String rawToken = SecureTokens.generate();
        Instant now = clock.instant();
        Instant expiresAt = now.plus(properties.ttl());
        UUID invitedBy = currentUserProvider.current().map(CurrentUser::userId).orElse(null);
        invitationRepository.save(new UserInvitation(user.getTenantId(), user.getId(), SecureTokens.sha256(rawToken),
                now, expiresAt, invitedBy));

        // Token goes in the URL FRAGMENT (#...): browsers never send the fragment to any server,
        // so it can't end up in server logs or Referer headers.
        String setupUrl = properties.acceptUrl() + "#token=" + rawToken;
        return new InvitationResult(user.getId(), user.getEmail(), setupUrl, expiresAt);
    }

    /** Public: the invited person sets their password. Afterwards they log in normally. */
    @Transactional
    public void accept(String rawToken, String newPassword) {
        Instant now = clock.instant();
        UserInvitation invitation = invitationRepository.findByTokenHash(SecureTokens.sha256(rawToken))
                .filter(inv -> inv.isUsable(now))
                .orElseThrow(InvitationInvalidException::new);

        User user = userRepository.findByIdAndTenantId(invitation.getUserId(), invitation.getTenantId())
                .filter(User::isInvited)
                .orElseThrow(InvitationInvalidException::new);

        user.acceptInvitation(passwordEncoder.encode(newPassword));
        invitation.markAccepted(now);
    }

    /**
     * @param setupUrl contains the raw token: show it ONCE to whoever sends it to the invitee; never log it.
     */
    public record InvitationResult(UUID userId, String email, String setupUrl, Instant expiresAt) {
    }

    /** Same answer for unknown, used, revoked and expired links (don't reveal which). */
    static class InvitationInvalidException extends OpsPilotException {
        InvitationInvalidException() {
            super(ErrorCode.INVITATION_INVALID,
                    "This invitation link is invalid or has expired. Ask your administrator for a new one.");
        }
    }
}
