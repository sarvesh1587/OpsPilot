package com.opspilot.common.exception;

/** 429. Too many attempts; try again after retryAfterSeconds (sent as the Retry-After header). */
public class TooManyRequestsException extends OpsPilotException {

    private final long retryAfterSeconds;

    public TooManyRequestsException(String message, long retryAfterSeconds) {
        super(ErrorCode.TOO_MANY_REQUESTS, message);
        this.retryAfterSeconds = retryAfterSeconds;
    }

    public long getRetryAfterSeconds() {
        return retryAfterSeconds;
    }
}
