package com.opspilot.common.exception;

/** 400 for input problems that Bean Validation annotations can't express (e.g. an unsupported sort field). */
public class InvalidRequestException extends OpsPilotException {

    public InvalidRequestException(String message) {
        super(ErrorCode.VALIDATION_FAILED, message);
    }
}
