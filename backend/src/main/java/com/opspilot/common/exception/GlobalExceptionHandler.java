package com.opspilot.common.exception;

import java.net.URI;
import java.time.Instant;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * Turns every exception into ONE consistent JSON error format (RFC 9457 "Problem Details"):
 *
 * <pre>
 * {
 *   "title": "Not Found",
 *   "status": 404,
 *   "detail": "Customer with id '42' was not found",
 *   "instance": "/api/v1/customers/42",
 *   "code": "RESOURCE_NOT_FOUND",
 *   "timestamp": "2026-11-25T20:50:00Z"
 * }
 * </pre>
 *
 * Extending ResponseEntityExceptionHandler gives us correct handling of all of Spring MVC's own
 * exceptions (malformed JSON, wrong HTTP method, unknown URL, ...) for free; we only add our fields.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    // ---------- Our own exceptions ----------

    /** 429 + Retry-After (seconds), so clients know when to try again. */
    @ExceptionHandler(TooManyRequestsException.class)
    ResponseEntity<ProblemDetail> handleTooManyRequests(TooManyRequestsException ex, HttpServletRequest request) {
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.getRetryAfterSeconds()))
                .body(problem(ex.getErrorCode(), ex.getMessage(), request.getRequestURI()));
    }

    @ExceptionHandler(OpsPilotException.class)
    ProblemDetail handleOpsPilotException(OpsPilotException ex, HttpServletRequest request) {
        return problem(ex.getErrorCode(), ex.getMessage(), request.getRequestURI());
    }

    // ---------- Security (also reached from the filter chain, see SecurityConfig) ----------

    @ExceptionHandler(AuthenticationException.class)
    ProblemDetail handleAuthentication(AuthenticationException ex, HttpServletRequest request) {
        return problem(ErrorCode.UNAUTHENTICATED, "Authentication is required to access this resource",
                request.getRequestURI());
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return problem(ErrorCode.ACCESS_DENIED, "You do not have permission to perform this action",
                request.getRequestURI());
    }

    // ---------- Database constraint safety net ----------

    /**
     * A UNIQUE / FOREIGN KEY / CHECK constraint fired. Services should check first and throw a
     * ConflictException with a friendly message; this catches the race where two requests pass the
     * check at the same time. We never echo the SQL error: it leaks table and constraint names.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Data integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return problem(ErrorCode.CONFLICT, "The request conflicts with existing data", request.getRequestURI());
    }

    /** @Version check failed at commit: two people saved the same record at the same time. */
    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ProblemDetail handleOptimisticLock(ObjectOptimisticLockingFailureException ex, HttpServletRequest request) {
        return problem(ErrorCode.CONFLICT, "The record was modified by someone else. Reload and try again.",
                request.getRequestURI());
    }

    // ---------- Last resort ----------

    @ExceptionHandler(Exception.class)
    ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        // Full stack trace goes to the LOG for us; the client gets a generic message (no internals leaked).
        log.error("Unexpected error on {} {}", request.getMethod(), request.getRequestURI(), ex);
        return problem(ErrorCode.INTERNAL_ERROR, "An unexpected error occurred", request.getRequestURI());
    }

    // ---------- Bean Validation (@Valid @RequestBody) ----------

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(
            MethodArgumentNotValidException ex, HttpHeaders headers, HttpStatusCode status, WebRequest request) {

        List<FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new FieldViolation(error.getField(), error.getDefaultMessage()))
                .toList();

        ProblemDetail body = problem(ErrorCode.VALIDATION_FAILED, "One or more fields are invalid", path(request));
        body.setProperty("errors", violations);
        return ResponseEntity.badRequest().body(body);
    }

    // ---------- Every other Spring MVC exception (400 malformed JSON, 404, 405, ...) ----------

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception ex, Object body, HttpHeaders headers, HttpStatusCode statusCode, WebRequest request) {

        ResponseEntity<Object> response = super.handleExceptionInternal(ex, body, headers, statusCode, request);
        if (response != null && response.getBody() instanceof ProblemDetail problemDetail) {
            problemDetail.setProperty("code", codeFor(statusCode).name());
            problemDetail.setProperty("timestamp", Instant.now());
            problemDetail.setInstance(URI.create(path(request)));
        }
        return response;
    }

    // ---------- helpers ----------

    private static ProblemDetail problem(ErrorCode code, String detail, String path) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(code.status(), detail);
        problem.setInstance(URI.create(path));
        problem.setProperty("code", code.name());
        problem.setProperty("timestamp", Instant.now());
        return problem;
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        return switch (HttpStatus.valueOf(status.value())) {
            case BAD_REQUEST -> ErrorCode.MALFORMED_REQUEST;
            case NOT_FOUND -> ErrorCode.RESOURCE_NOT_FOUND;
            case METHOD_NOT_ALLOWED -> ErrorCode.METHOD_NOT_ALLOWED;
            case CONFLICT -> ErrorCode.CONFLICT;
            default -> status.is4xxClientError() ? ErrorCode.MALFORMED_REQUEST : ErrorCode.INTERNAL_ERROR;
        };
    }

    private static String path(WebRequest request) {
        return request instanceof ServletWebRequest servletRequest
                ? servletRequest.getRequest().getRequestURI()
                : "";
    }

    /** One invalid field: { "field": "email", "message": "must be a well-formed email address" }. */
    public record FieldViolation(String field, String message) {
    }
}
