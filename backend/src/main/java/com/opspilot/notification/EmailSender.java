package com.opspilot.notification;

/** Delivers one email. Implementations: LogEmailSender (local/test default) and SmtpEmailSender (opspilot.mail.mode=smtp). */
public interface EmailSender {

    /** "LOG" or "SMTP", stored on the outbox row so nobody mistakes a logged email for a delivered one. */
    String channel();

    /** Throws on failure; the dispatcher retries. */
    void send(String to, String subject, String body);
}
