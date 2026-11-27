package com.opspilot.user;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ErrorCode;
import com.opspilot.common.exception.OpsPilotException;
import com.opspilot.common.security.SecureTokens;

/**
 * Forgot password (D-072). Same idea as invitations (D-057): the request only queues an email; the worker asks
 * {@link #issueLinkForEmail} for a fresh one-time link at send time, so the raw token is never stored anywhere.
 */
@Service
public class PasswordResetService {

    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final PasswordResetProperties properties;
    private final ApplicationEventPublisher events;
    private final Clock clock;

    public PasswordResetService(UserRepository users, JdbcTemplate jdbc, PasswordEncoder passwordEncoder,
                                PasswordResetProperties properties, ApplicationEventPublisher events, Clock clock) {
        this.users = users;
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.properties = properties;
        this.events = events;
        this.clock = clock;
    }

    /** Queues a reset email for an ACTIVE tenant user. The caller already checked the organization is active. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void request(User user) {
        if (user.getTenantId() == null || !user.isActive()) {
            return; // platform admins and INVITED/DISABLED users: silently nothing (the caller answers the same way)
        }
        events.publishEvent(new PasswordResetRequestedEvent(user.getTenantId(), user.getId(), user.getEmail(),
                user.getFullName()));
    }

    /**
     * For the email worker: revokes older open links and creates a new one. Empty when the person is no longer
     * ACTIVE (the email is then cancelled).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<String> issueLinkForEmail(UUID tenantId, UUID userId) {
        Optional<User> user = users.findByIdAndTenantId(userId, tenantId).filter(User::isActive);
        if (user.isEmpty()) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        revokeOpen(userId, now);
        String raw = SecureTokens.generate();
        jdbc.update("""
                INSERT INTO password_reset_tokens (id, tenant_id, user_id, token_hash, created_at, expires_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), tenantId, userId, SecureTokens.sha256(raw), Timestamp.from(now),
                Timestamp.from(now.plus(properties.ttl())));
        // fragment (#...): never sent to a server, so never in access logs or Referer headers
        return Optional.of(properties.resetUrl() + "#token=" + raw);
    }

    /** Public: sets the new password, uses up the link and ends every existing session of the user. */
    @Transactional
    public void confirm(String rawToken, String newPassword) {
        Instant now = clock.instant();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, tenant_id, user_id FROM password_reset_tokens
                WHERE token_hash = ? AND used_at IS NULL AND revoked_at IS NULL AND expires_at > ?
                FOR UPDATE
                """, SecureTokens.sha256(rawToken), Timestamp.from(now));
        if (rows.isEmpty()) {
            throw new ResetLinkInvalidException();
        }
        Map<String, Object> row = rows.getFirst();
        User user = users.findByIdAndTenantId((UUID) row.get("user_id"), (UUID) row.get("tenant_id"))
                .filter(User::isActive)
                .orElseThrow(ResetLinkInvalidException::new);
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        jdbc.update("UPDATE password_reset_tokens SET used_at = ? WHERE id = ?", Timestamp.from(now), row.get("id"));
        revokeOpen(user.getId(), now);
        events.publishEvent(new PasswordChangedEvent(user.getId()));
    }

    private void revokeOpen(UUID userId, Instant now) {
        jdbc.update("UPDATE password_reset_tokens SET revoked_at = ? WHERE user_id = ? AND used_at IS NULL AND revoked_at IS NULL",
                Timestamp.from(now), userId);
    }

    /** Same answer for unknown, used, revoked and expired links. */
    static class ResetLinkInvalidException extends OpsPilotException {
        ResetLinkInvalidException() {
            super(ErrorCode.PASSWORD_RESET_INVALID,
                    "This reset link is invalid or has expired. Ask for a new one on the sign-in page.");
        }
    }
}
