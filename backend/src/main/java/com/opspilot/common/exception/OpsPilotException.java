package com.opspilot.common.exception;

/**
 * Base class for every exception our own code throws on purpose.
 *
 * Unchecked (extends RuntimeException) so service methods don't need "throws" clauses,
 * and so @Transactional rolls back automatically (Spring rolls back on unchecked exceptions).
 */
public abstract class OpsPilotException extends RuntimeException {

    private final ErrorCode errorCode;

    protected OpsPilotException(ErrorCode errorCode, String message) {
        super(message);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
