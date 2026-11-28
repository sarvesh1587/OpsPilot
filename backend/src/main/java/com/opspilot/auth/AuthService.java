package com.opspilot.auth;

import java.time.Clock;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.auth.dto.AuthResponse;
import com.opspilot.auth.dto.LoginRequest;
import com.opspilot.auth.dto.PlatformLoginRequest;
import com.opspilot.auth.dto.UserSummary;
import com.opspilot.common.exception.UnauthenticatedException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;

/**
 * Login, refresh, logout and "who am I". All authentication business rules live here, not in the controller.
 */
@Service
public class AuthService {

    /**
     * ONE message for every login failure: unknown organization, unknown email, wrong password,
     * disabled user, suspended organization. Different messages would let an attacker discover which
     * organizations and emails exist ("user enumeration").
     */
    static final String INVALID_CREDENTIALS = "Invalid organization code, email or password";

    private final TenantRepository tenantRepository;
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AccessTokenService accessTokenService;
    private final RefreshTokenService refreshTokenService;
    private final Clock clock;
    private final LoginThrottle throttle;
    private final io.micrometer.core.instrument.MeterRegistry metrics;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final com.opspilot.user.PasswordResetService passwordResets;

    /**
     * A real BCrypt hash of a random value. When the user doesn't exist we still run one BCrypt check
     * against it, so "unknown email" takes as long as "wrong password" (prevents timing-based enumeration).
     */
    private final String dummyPasswordHash;

    public AuthService(TenantRepository tenantRepository, UserRepository userRepository,
                       PasswordEncoder passwordEncoder, AccessTokenService accessTokenService,
                       RefreshTokenService refreshTokenService, Clock clock, LoginThrottle throttle,
                       io.micrometer.core.instrument.MeterRegistry metrics,
                       org.springframework.context.ApplicationEventPublisher events,
                       com.opspilot.user.PasswordResetService passwordResets) {
        this.events = events;
        this.passwordResets = passwordResets;
        this.tenantRepository = tenantRepository;
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.accessTokenService = accessTokenService;
        this.refreshTokenService = refreshTokenService;
        this.clock = clock;
        this.throttle = throttle;
        this.metrics = metrics;
        this.dummyPasswordHash = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    @Transactional
    public LoginResult login(LoginRequest request) {
        String throttleKey = LoginThrottle.key(request.organizationCode(), request.email());
        checkThrottle(throttleKey);
        Optional<Tenant> tenant = tenantRepository.findByCode(request.organizationCode().trim().toLowerCase(Locale.ROOT));
        Optional<User> user = tenant.flatMap(t ->
                userRepository.findByTenantIdAndEmail(t.getId(), User.normalizeEmail(request.email())));

        boolean passwordOk = passwordMatches(request.password(), user);
        boolean allowed = passwordOk && user.get().isActive() && tenant.get().isActive();
        if (!allowed) {
            throttle.recordFailure(throttleKey);
            loginCounted("failure");
            throw new UnauthenticatedException(INVALID_CREDENTIALS);
        }
        throttle.recordSuccess(throttleKey);
        loginCounted("success");
        return startSession(user.get(), tenant.get());
    }

    @Transactional
    public LoginResult platformLogin(PlatformLoginRequest request) {
        String throttleKey = LoginThrottle.key("platform", request.email());
        checkThrottle(throttleKey);
        Optional<User> user = userRepository.findByTenantIdIsNullAndEmail(User.normalizeEmail(request.email()));

        boolean allowed = passwordMatches(request.password(), user) && user.get().isActive();
        if (!allowed) {
            throttle.recordFailure(throttleKey);
            loginCounted("failure");
            throw new UnauthenticatedException("Invalid email or password");
        }
        throttle.recordSuccess(throttleKey);
        loginCounted("success");
        return startSession(user.get(), null);
    }

    /** See RefreshTokenService.rotate for why noRollbackFor is needed. */
    @Transactional(noRollbackFor = UnauthenticatedException.class)
    public LoginResult refresh(String rawRefreshToken) {
        if (rawRefreshToken == null || rawRefreshToken.isBlank()) {
            throw new UnauthenticatedException("Your session has expired. Please log in again.");
        }
        RefreshTokenService.Rotation rotation = refreshTokenService.rotate(rawRefreshToken);

        // The user may have been disabled, or the organization suspended, since the last login.
        User user = userRepository.findById(rotation.userId()).orElse(null);
        Tenant tenant = user == null || user.getTenantId() == null
                ? null
                : tenantRepository.findById(user.getTenantId()).orElse(null);
        boolean stillAllowed = user != null && user.isActive()
                && (user.getTenantId() == null || (tenant != null && tenant.isActive()));
        if (!stillAllowed) {
            refreshTokenService.revokeFamily(rotation.familyId());
            throw new UnauthenticatedException("Your session has expired. Please log in again.");
        }

        AccessTokenService.IssuedAccessToken accessToken = accessTokenService.issue(user);
        return new LoginResult(
                AuthResponse.bearer(accessToken.value(), accessToken.expiresInSeconds(), UserSummary.of(user, tenant)),
                rotation.newRawToken());
    }

    public void logout(String rawRefreshToken) {
        if (rawRefreshToken != null && !rawRefreshToken.isBlank()) {
            refreshTokenService.revokeFamilyOf(rawRefreshToken);
        }
    }

    @Transactional(readOnly = true)
    public UserSummary me(CurrentUser currentUser) {
        User user = userRepository.findById(currentUser.userId())
                .orElseThrow(() -> new UnauthenticatedException("Authentication is required"));
        Tenant tenant = user.getTenantId() == null ? null : tenantRepository.findById(user.getTenantId()).orElse(null);
        return UserSummary.of(user, tenant);
    }

    /** The caller's own screen language; nobody can set it for someone else (D-080). */
    @Transactional
    public UserSummary changeLanguage(CurrentUser currentUser, String language) {
        User user = userRepository.findById(currentUser.userId())
                .orElseThrow(() -> new UnauthenticatedException("Authentication is required"));
        user.changeLanguage(language);
        Tenant tenant = user.getTenantId() == null ? null : tenantRepository.findById(user.getTenantId()).orElse(null);
        return UserSummary.of(user, tenant);
    }

    /**
     * Forgot password. Always the same silent answer, whether or not the organization or email exists (no
     * enumeration); an email goes out only for an ACTIVE user of an ACTIVE organization (D-072).
     */
    @Transactional
    public void requestPasswordReset(String organizationCode, String email) {
        tenantRepository.findByCode(organizationCode.trim().toLowerCase(Locale.ROOT))
                .filter(Tenant::isActive)
                .flatMap(t -> userRepository.findByTenantIdAndEmail(t.getId(), User.normalizeEmail(email)))
                .ifPresent(passwordResets::request);
    }

    /**
     * Logged-in password change. Checks the current password (throttled like a login), then ends every session of
     * the user, including other devices, and starts a fresh one for this device.
     */
    @Transactional(noRollbackFor = WrongPasswordException.class)
    public LoginResult changePassword(CurrentUser me, String currentPassword, String newPassword) {
        String throttleKey = LoginThrottle.key("password-change", me.userId().toString());
        checkThrottle(throttleKey);
        User user = userRepository.findById(me.userId())
                .orElseThrow(() -> new UnauthenticatedException("Authentication is required"));
        if (!passwordMatches(currentPassword, Optional.of(user))) {
            throttle.recordFailure(throttleKey);
            throw new WrongPasswordException();
        }
        throttle.recordSuccess(throttleKey);
        user.changePasswordHash(passwordEncoder.encode(newPassword));
        events.publishEvent(new com.opspilot.user.PasswordChangedEvent(user.getId())); // revokes all refresh tokens
        Tenant tenant = user.getTenantId() == null ? null : tenantRepository.findById(user.getTenantId()).orElse(null);
        return startSession(user, tenant);
    }

    static class WrongPasswordException extends com.opspilot.common.exception.OpsPilotException {
        WrongPasswordException() {
            super(com.opspilot.common.exception.ErrorCode.WRONG_PASSWORD, "Your current password is not correct");
        }
    }

    private void checkThrottle(String key) {
        try {
            throttle.checkAllowed(key);
        } catch (com.opspilot.common.exception.TooManyRequestsException ex) {
            loginCounted("locked");
            throw ex;
        }
    }

    /** opspilot.logins{result}: a sudden rise of "failure" or "locked" is an attack signal worth an alert. */
    private void loginCounted(String result) {
        metrics.counter("opspilot.logins", "result", result).increment();
    }

    private LoginResult startSession(User user, Tenant tenantOrNull) {
        user.recordSuccessfulLogin(clock.instant()); // saved automatically at commit (dirty checking)
        AccessTokenService.IssuedAccessToken accessToken = accessTokenService.issue(user);
        String refreshToken = refreshTokenService.issueForNewLogin(user.getId());
        return new LoginResult(
                AuthResponse.bearer(accessToken.value(), accessToken.expiresInSeconds(), UserSummary.of(user, tenantOrNull)),
                refreshToken);
    }

    private boolean passwordMatches(String rawPassword, Optional<User> user) {
        // INVITED users have no password yet: compare against the dummy so timing stays the same
        String hash = user.map(User::getPasswordHash).orElse(dummyPasswordHash);
        if (hash == null) {
            hash = dummyPasswordHash;
        }
        boolean matches = passwordEncoder.matches(rawPassword, hash);
        return user.isPresent() && user.get().getPasswordHash() != null && matches;
    }

    /** body goes into the JSON response; refreshToken goes into the HttpOnly cookie (never into JSON). */
    public record LoginResult(AuthResponse body, String refreshToken) {
    }
}
