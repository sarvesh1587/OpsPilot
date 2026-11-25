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
import com.opspilot.auth.dto.PlatformLoginRequest;
import com.opspilot.auth.dto.UserSummary;
import com.opspilot.common.security.CurrentUserProvider;

/**
 * HTTP layer only: read input, call AuthService, put the refresh token into a cookie.
 * No business rules here. Contracts: docs/API_DOCUMENTATION.md section 3.
 */
@RestController
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenCookies cookies;
    private final CurrentUserProvider currentUserProvider;

    public AuthController(AuthService authService, RefreshTokenCookies cookies,
                          CurrentUserProvider currentUserProvider) {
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

    private ResponseEntity<AuthResponse> withRefreshCookie(AuthService.LoginResult result) {
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.create(result.refreshToken()).toString())
                // tokens must never be stored by browser/proxy caches
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .body(result.body());
    }
}
