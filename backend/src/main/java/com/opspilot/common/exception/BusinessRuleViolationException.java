package com.opspilot.common.exception;

/**
 * 422. The request is well-formed but breaks a business rule,
 * e.g. "a rejected service request cannot be converted into a work order".
 */
public class BusinessRuleViolationException extends OpsPilotException {

    public BusinessRuleViolationException(String message) {
        super(ErrorCode.BUSINESS_RULE_VIOLATION, message);
    }
}
