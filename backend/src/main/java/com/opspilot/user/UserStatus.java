package com.opspilot.user;

/** Matches CHECK constraint ck_users_status. */
public enum UserStatus {
    /** Created by someone else; no password until the invitation is accepted. Cannot log in. */
    INVITED,
    ACTIVE,
    DISABLED
}
