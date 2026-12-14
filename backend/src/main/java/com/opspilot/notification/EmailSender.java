package com.opspilot.notification;

/** Delivers one email. Implementations (see MailConfig): log (local/test default), smtp and gmail-api. */
public interface EmailSender {

    /** "LOG", "SMTP" or "GMAIL", stored on the outbox row so nobody mistakes a logged email for a delivered one. */
    String channel();

    /** Throws on failure; the dispatcher retries. */
    void send(String to, String subject, String body);
}
