package com.opspilot.auth;

import java.time.Clock;

import lombok.extern.slf4j.Slf4j;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import com.opspilot.user.UserDeactivatedEvent;

/**
 * Reacts to "user disabled" by revoking all of that user's refresh tokens.
 *
 * Plain @EventListener runs synchronously INSIDE the publisher's transaction: the disable and the revocation
 * commit together or roll back together. (An @TransactionalEventListener(AFTER_COMMIT) would run later in a
 * separate step, and a failure there would leave a disabled user with working sessions.)
 */
@Slf4j
@Component
class SessionRevocationListener {

    private final RefreshTokenRepository refreshTokens;
    private final Clock clock;

    SessionRevocationListener(RefreshTokenRepository refreshTokens, Clock clock) {
        this.refreshTokens = refreshTokens;
        this.clock = clock;
    }

    @EventListener
    void onUserDeactivated(UserDeactivatedEvent event) {
        int revoked = refreshTokens.revokeAllForUser(event.userId(), clock.instant());
        log.info("User {} disabled; revoked {} refresh token(s)", event.userId(), revoked);
    }

    /** New password: sign out every device (a thief who had the old password loses access too). D-072. */
    @EventListener
    void onPasswordChanged(com.opspilot.user.PasswordChangedEvent event) {
        int revoked = refreshTokens.revokeAllForUser(event.userId(), clock.instant());
        log.info("User {} changed password; revoked {} refresh token(s)", event.userId(), revoked);
    }
}
