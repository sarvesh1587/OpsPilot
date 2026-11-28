package com.opspilot.common.exception;

import org.springframework.http.HttpStatus;

/**
 * Stable, machine-readable error codes returned in every error response as "code".
 *
 * The frontend switches on these codes (never on the human-readable "detail" text),
 * so renaming a code is a breaking API change.
 */
public enum ErrorCode {

    VALIDATION_FAILED(HttpStatus.BAD_REQUEST),
    MALFORMED_REQUEST(HttpStatus.BAD_REQUEST),
    UNAUTHENTICATED(HttpStatus.UNAUTHORIZED),
    ACCESS_DENIED(HttpStatus.FORBIDDEN),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED),
    CONFLICT(HttpStatus.CONFLICT),
    BUSINESS_RULE_VIOLATION(HttpStatus.UNPROCESSABLE_CONTENT),
    /** Invitation link unknown, already used, revoked or expired. Frontend shows "ask for a new link". */
    INVITATION_INVALID(HttpStatus.BAD_REQUEST),
    PASSWORD_RESET_INVALID(HttpStatus.BAD_REQUEST),
    WRONG_PASSWORD(HttpStatus.BAD_REQUEST),
    TOO_MANY_REQUESTS(HttpStatus.TOO_MANY_REQUESTS),
    /** Razorpay is down or refused the call (D-082). The customer can retry or pay another way. */
    PAYMENT_PROVIDER_UNAVAILABLE(HttpStatus.BAD_GATEWAY),
    /** The payment proof from the checkout or webhook does not match: never recorded. */
    PAYMENT_SIGNATURE_INVALID(HttpStatus.BAD_REQUEST),
    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR);

    private final HttpStatus status;

    ErrorCode(HttpStatus status) {
        this.status = status;
    }

    public HttpStatus status() {
        return status;
    }
}
