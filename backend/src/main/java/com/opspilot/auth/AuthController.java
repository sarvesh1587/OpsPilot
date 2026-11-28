package com.opspilot.auth;

import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.auth.dto.AuthResponse;
import com.opspilot.auth.dto.LoginRequest;
import com.opspilot.auth.dto.PasswordRequests;
import com.opspilot.auth.dto.PlatformLoginRequest;
import com.opspilot.auth.dto.UserSummary;
import com.opspilot.common.security.CurrentUserProvider;
import org.springframework.web.bind.annotation.PutMapping;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.NotNull;

/**
 * HTTP layer only: read input, call AuthService, put the refresh token into a cookie.
 * No business rules here. Contracts: docs/API_DOCUMENTATION.md section 3.
 */
@RestController
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenCookies cookies;
    private final CurrentUserProvider currentUserProvider;
    private final com.opspilot.user.PasswordResetService passwordResets;

    public AuthController(AuthService authService, RefreshTokenCookies cookies,
                          CurrentUserProvider currentUserProvider, com.opspilot.user.PasswordResetService passwordResets) {
        this.passwordResets = passwordResets;
        this.authService = authService;
        this.cookies = cookies;
        this.currentUserProvider = currentUserProvider;
    }

    @PostMapping("/api/v1/auth/login")
    public ResponseEntity<AuthResponse> login(@Valid @RequestBody LoginRequest request) {
        return withRefreshCookie(authService.login(request));
    }

    @PostMapping("/api/v1/platform/auth/login")
    public ResponseEntity<AuthResponse> platformLogin(@Valid @RequestBody PlatformLoginRequest request) {
        return withRefreshCookie(authService.platformLogin(request));
    }

    @PostMapping("/api/v1/auth/refresh")
    public ResponseEntity<AuthResponse> refresh(
            @CookieValue(name = RefreshTokenCookies.NAME, required = false) String refreshToken) {
        return withRefreshCookie(authService.refresh(refreshToken));
    }

    @PostMapping("/api/v1/auth/logout")
    public ResponseEntity<Void> logout(
            @CookieValue(name = RefreshTokenCookies.NAME, required = false) String refreshToken) {
        authService.logout(refreshToken);
        return ResponseEntity.noContent()
                .header(HttpHeaders.SET_COOKIE, cookies.clear().toString())
                .build();
    }

    @GetMapping("/api/v1/auth/me")
    public UserSummary me() {
        return authService.me(currentUserProvider.require());
    }

    public record LanguageRequest(
            @NotNull @Pattern(regexp = "en|hi", message = "must be en or hi") String language) {
    }

    @PutMapping("/api/v1/auth/me/language")
    public UserSummary changeLanguage(@Valid @RequestBody LanguageRequest body) {
        return authService.changeLanguage(currentUserProvider.require(), body.language());
    }

    /** Forgot password: always 202 with no detail, whether or not the account exists (D-072). */
    @PostMapping("/api/v1/auth/password-reset")
    public ResponseEntity<Void> requestReset(@Valid @RequestBody PasswordRequests.ResetRequest body) {
        authService.requestPasswordReset(body.organizationCode(), body.email());
        return ResponseEntity.accepted().build();
    }

    @PostMapping("/api/v1/auth/password-reset/confirm")
    public ResponseEntity<Void> confirmReset(@Valid @RequestBody PasswordRequests.ResetConfirm body) {
        passwordResets.confirm(body.token(), body.password());
        return ResponseEntity.noContent().build();
    }

    /** Logged in: new password; other devices are signed out, this one gets a fresh session. */
    @PostMapping("/api/v1/auth/password")
    public ResponseEntity<AuthResponse> changePassword(@Valid @RequestBody PasswordRequests.Change body) {
        return withRefreshCookie(authService.changePassword(currentUserProvider.require(), body.currentPassword(),
                body.newPassword()));
    }

    private ResponseEntity<AuthResponse> withRefreshCookie(AuthService.LoginResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(result.refreshToken()).toString())
                // tokens must never be stored by browser/proxy caches
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(result.body());
    }
}
