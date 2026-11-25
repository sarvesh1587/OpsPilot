package com.opspilot.common.exception;

/**
 * 404. Also used when a record exists but belongs to ANOTHER tenant:
 * answering 403 there would leak "this id exists in some other organization".
 */
public class ResourceNotFoundException extends OpsPilotException {

    public ResourceNotFoundException(String resource, Object id) {
        super(ErrorCode.RESOURCE_NOT_FOUND, resource + " with id '" + id + "' was not found");
    }
}
