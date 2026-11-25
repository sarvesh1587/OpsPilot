package com.opspilot.auth;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.UnauthenticatedException;
import com.opspilot.common.security.SecureTokens;

/**
 * Issues, rotates and revokes refresh tokens (D-016).
 *
 * Rotation: every successful refresh revokes the presented token and issues a new one in the same family.
 * Reuse detection: presenting an ALREADY-REVOKED token means two parties hold copies (one is a thief),
 * so the whole family is revoked and both must log in again.
 */
@Slf4j
@Service
class RefreshTokenService {

    private static final String SESSION_EXPIRED = "Your session has expired. Please log in again.";

    private final RefreshTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;

    RefreshTokenService(RefreshTokenRepository repository, AuthProperties properties, Clock clock) {
        this.repository = repository;
        this.properties = properties;
        this.clock = clock;
    }

    /** New login = new family. Returns the RAW token (goes into the cookie); only its hash is stored. */
    @Transactional
    public String issueForNewLogin(UUID userId) {
        return issue(userId, UUID.randomUUID());
    }

    /**
     * noRollbackFor: when we detect reuse we revoke the family AND throw 401. A normal RuntimeException would
     * roll the transaction back and silently undo the revocation, which is exactly the protection we wanted.
     */
    @Transactional(noRollbackFor = UnauthenticatedException.class)
    public Rotation rotate(String rawToken) {
        Instant now = clock.instant();
        RefreshToken current = repository.findByTokenHash(hash(rawToken))
                .orElseThrow(() -> new UnauthenticatedException(SESSION_EXPIRED));

        if (current.isRevoked()) {
            int revoked = repository.revokeFamily(current.getFamilyId(), now);
            log.warn("Refresh token reuse detected for user {} (family {}); revoked {} active token(s)",
                    current.getUserId(), current.getFamilyId(), revoked);
            throw new UnauthenticatedException(SESSION_EXPIRED);
        }
        if (current.isExpired(now)) {
            throw new UnauthenticatedException(SESSION_EXPIRED);
        }

        current.revoke(now);
        String next = issue(current.getUserId(), current.getFamilyId());
        return new Rotation(current.getUserId(), current.getFamilyId(), next);
    }

    /** Logout: end this login's whole chain. Unknown tokens are ignored (logout must always "succeed"). */
    @Transactional
    public void revokeFamilyOf(String rawToken) {
        repository.findByTokenHash(hash(rawToken))
                .ifPresent(token -> repository.revokeFamily(token.getFamilyId(), clock.instant()));
    }

    /** Used when the user or tenant turned out to be disabled during a refresh. */
    @Transactional
    public void revokeFamily(UUID familyId) {
        repository.revokeFamily(familyId, clock.instant());
    }

    private String issue(UUID userId, UUID familyId) {
        String raw = SecureTokens.generate();

        Instant now = clock.instant();
        repository.save(new RefreshToken(userId, hash(raw), familyId, now, now.plus(properties.refreshTokenTtl())));
        return raw;
    }

    /** Hash used for storage and lookup (see SecureTokens for why SHA-256, not BCrypt). */
    static String hash(String rawToken) {
        return SecureTokens.sha256(rawToken);
    }

    record Rotation(UUID userId, UUID familyId, String newRawToken) {
    }
}
