package com.opspilot.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.UnauthenticatedException;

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

    private static final int TOKEN_BYTES = 32; // 256 bits of randomness
    private static final String SESSION_EXPIRED = "Your session has expired. Please log in again.";

    private final RefreshTokenRepository repository;
    private final AuthProperties properties;
    private final Clock clock;
    private final SecureRandom secureRandom = new SecureRandom();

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
        byte[] bytes = new byte[TOKEN_BYTES];
        secureRandom.nextBytes(bytes);
        String raw = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);

        Instant now = clock.instant();
        repository.save(new RefreshToken(userId, hash(raw), familyId, now, now.plus(properties.refreshTokenTtl())));
        return raw;
    }

    /**
     * SHA-256, not BCrypt: the token is 256 random bits, so it can't be brute-forced like a human password,
     * and we need to LOOK IT UP by hash (BCrypt's random salt would make that impossible).
     */
    static String hash(String rawToken) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    record Rotation(UUID userId, UUID familyId, String newRawToken) {
    }
}
