package com.opspilot.common.exception;

/** 409. The request clashes with current state, e.g. "an organization with this code already exists". */
public class ConflictException extends OpsPilotException {

    public ConflictException(String message) {
        super(ErrorCode.CONFLICT, message);
    }
}
