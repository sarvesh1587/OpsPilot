package com.opspilot.common.exception;

/**
 * 401 thrown by OUR code (login and refresh), as opposed to Spring Security's own AuthenticationException
 * which the filter chain throws for a missing or invalid bearer token.
 */
public class UnauthenticatedException extends OpsPilotException {

    public UnauthenticatedException(String message) {
        super(ErrorCode.UNAUTHENTICATED, message);
    }
}
