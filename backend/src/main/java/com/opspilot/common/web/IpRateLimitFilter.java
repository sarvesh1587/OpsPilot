package com.opspilot.common.web;

import java.io.IOException;
import java.time.Clock;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import com.opspilot.common.exception.TooManyRequestsException;

/**
 * Per-IP rate limit (D-074): fixed one-minute windows counted in memory.
 * - "auth" group (login, password reset, signup, invitation accept): few requests, because each one is a guess or
 *   sends an email. Default 20 per minute per IP.
 * - every other /api/** request: a generous 600 per minute per IP, only to stop a runaway script.
 * Runs before Spring Security, so floods are rejected before any token check or database work. The per-account
 * login throttle in PostgreSQL (D-044) still applies on top; this one catches one IP trying many accounts.
 *
 * Client IP = request.getRemoteAddr(). Behind a load balancer that is the LB, unless Tomcat is told to trust
 * X-Forwarded-For (server.forward-headers-strategy=native in the prod profile). Never read the header ourselves:
 * any client can send a fake one.
 *
 * Counts are per instance: with 3 instances an IP gets up to 3x the limit. Fine as abuse protection; an exact
 * global limit would need a shared store (Redis), which D-045 keeps out until it is really needed.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class IpRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> AUTH_PATHS = Set.of("/api/v1/auth/login", "/api/v1/platform/auth/login",
            "/api/v1/auth/password-reset", "/api/v1/auth/password-reset/confirm", "/api/v1/invitations/accept",
            "/api/v1/signup", "/api/v1/signup/code-available");

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final boolean enabled;
    private final int authPerMinute;
    private final int apiPerMinute;
    private final Clock clock;
    private final HandlerExceptionResolver resolver;

    public IpRateLimitFilter(@Value("${opspilot.rate-limit.enabled:true}") boolean enabled,
                             @Value("${opspilot.rate-limit.auth-per-minute:20}") int authPerMinute,
                             @Value("${opspilot.rate-limit.api-per-minute:600}") int apiPerMinute,
                             org.springframework.beans.factory.ObjectProvider<Clock> clock,
                             @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        this.enabled = enabled;
        this.authPerMinute = authPerMinute;
        this.apiPerMinute = apiPerMinute;
        // web-slice tests load filters without the app's Clock bean
        this.clock = clock.getIfAvailable(Clock::systemUTC);
        this.resolver = resolver;
    }

    private record Window(long minute, AtomicInteger count) {
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !enabled || !request.getRequestURI().startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        boolean auth = AUTH_PATHS.contains(request.getRequestURI());
        int limit = auth ? authPerMinute : apiPerMinute;
        long nowMillis = clock.millis();
        long minute = nowMillis / 60_000;
        String key = (auth ? "auth|" : "api|") + request.getRemoteAddr();
        Window w = windows.compute(key, (k, old) -> old == null || old.minute() != minute
                ? new Window(minute, new AtomicInteger()) : old);
        if (w.count().incrementAndGet() > limit) {
            long retryAfter = Math.max(1, 60 - (nowMillis / 1000) % 60);
            resolver.resolveException(request, response, null, new TooManyRequestsException(
                    "Too many requests from your network. Try again in " + retryAfter + " seconds.", retryAfter));
            return;
        }
        chain.doFilter(request, response);
    }

    /** Drop finished windows so the map doesn't grow with every IP ever seen. */
    @Scheduled(fixedDelay = 60_000)
    void evictOld() {
        long minute = clock.millis() / 60_000;
        windows.values().removeIf(w -> w.minute() < minute);
    }
}
