package com.opspilot.common.validation;

import java.time.ZoneId;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/** Logic behind @ValidTimeZone. ZoneId.getAvailableZoneIds() is the JDK's list of region ids. */
public class TimeZoneValidator implements ConstraintValidator<ValidTimeZone, String> {

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        // Region ids only ("Asia/Kolkata"), not raw offsets like "+05:30" which ignore daylight-saving rules
        return value == null || ZoneId.getAvailableZoneIds().contains(value);
    }
}
