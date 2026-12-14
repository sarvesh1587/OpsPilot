package com.opspilot.notification;

import java.net.URI;
import java.time.Clock;
import java.util.Locale;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Which EmailSender runs is chosen by configuration, never by code changes (D-083):
 * opspilot.mail.mode=log (default) only logs a masked address and the subject, never the body;
 * opspilot.mail.mode=smtp really sends through an SMTP server (Gmail with an App Password, Brevo, Resend ...),
 * using the OPSPILOT_SMTP_* values from .env or the environment;
 * opspilot.mail.mode=gmail-api really sends through the Gmail API over HTTPS (OPSPILOT_GMAIL_* values), for hosts
 * that block the SMTP ports, such as Render's free plan.
 *
 * In smtp mode a missing username/password stops the app at start-up with a plain message, instead of every email
 * failing quietly later.
 */
@Configuration
@EnableScheduling
class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);
    /** Never let one slow SMTP server hold the dispatcher (and its DB rows) for minutes. */
    static final String TIMEOUT_MS = "10000";

    @Bean
    EmailSender emailSender(@Value("${opspilot.mail.mode:log}") String mode,
                            @Value("${opspilot.mail.from:}") String from,
                            @Value("${opspilot.mail.from-name:OpsPilot}") String fromName,
                            @Value("${opspilot.mail.smtp.host:}") String host,
                            @Value("${opspilot.mail.smtp.port:587}") int port,
                            @Value("${opspilot.mail.smtp.username:}") String username,
                            @Value("${opspilot.mail.smtp.password:}") String password,
                            @Value("${opspilot.mail.smtp.starttls:true}") boolean starttls,
                            @Value("${opspilot.mail.gmail.client-id:}") String gmailClientId,
                            @Value("${opspilot.mail.gmail.client-secret:}") String gmailClientSecret,
                            @Value("${opspilot.mail.gmail.refresh-token:}") String gmailRefreshToken) {
        switch (mode.trim().toLowerCase(Locale.ROOT)) {
            case "", "log" -> {
                log.info("Email mode: LOG. Emails are only written to the log, nothing is sent "
                        + "(set OPSPILOT_MAIL_MODE=smtp to send for real).");
                return logSender();
            }
            case "smtp" -> {
                SmtpSettings s = SmtpSettings.of(host, port, username, password, starttls, from, fromName);
                log.info("Email mode: SMTP via {}:{} as {}", s.host(), s.port(), mask(s.username()));
                return smtpSender(s.mailSender(), s.fromHeader());
            }
            case "gmail-api" -> {
                EmailSender sender = gmailApiSender(gmailClientId, gmailClientSecret, gmailRefreshToken, from, fromName,
                        GmailApiEmailSender.GOOGLE_TOKEN_URI, GmailApiEmailSender.GMAIL_SEND_URI, Clock.systemUTC());
                log.info("Email mode: GMAIL API (HTTPS) as {}", mask(from.trim()));
                return sender;
            }
            default -> throw new IllegalStateException(
                    "OPSPILOT_MAIL_MODE must be 'log', 'smtp' or 'gmail-api', not '" + mode + "'");
        }
    }

    static EmailSender logSender() {
        return new EmailSender() {
            @Override
            public String channel() {
                return "LOG";
            }

            @Override
            public void send(String to, String subject, String body) {
                log.info("Email (log mode, not sent) to {}: {}", mask(to), subject);
            }
        };
    }

    static EmailSender smtpSender(JavaMailSender mailSender, String fromHeader) {
        return new EmailSender() {
            @Override
            public String channel() {
                return "SMTP";
            }

            @Override
            public void send(String to, String subject, String body) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(fromHeader);
                message.setTo(to);
                message.setSubject(subject);
                message.setText(body);
                mailSender.send(message);
            }
        };
    }

    static GmailApiEmailSender gmailApiSender(String clientId, String clientSecret, String refreshToken, String from,
                                              String fromName, URI tokenUri, URI sendUri, Clock clock) {
        clientId = clientId == null ? "" : clientId.trim();
        clientSecret = clientSecret == null ? "" : clientSecret.trim();
        refreshToken = refreshToken == null ? "" : refreshToken.trim();
        if (clientId.isEmpty() || clientSecret.isEmpty() || refreshToken.isEmpty()) {
            throw new IllegalStateException("OPSPILOT_MAIL_MODE=gmail-api needs OPSPILOT_GMAIL_CLIENT_ID, "
                    + "OPSPILOT_GMAIL_CLIENT_SECRET and OPSPILOT_GMAIL_REFRESH_TOKEN (see scripts/gmail-oauth.mjs)");
        }
        String address = from == null ? "" : from.trim();
        if (!address.contains("@")) {
            throw new IllegalStateException("OPSPILOT_MAIL_MODE=gmail-api needs OPSPILOT_MAIL_FROM = the Gmail address "
                    + "that approved the access");
        }
        return new GmailApiEmailSender(clientId, clientSecret, refreshToken, fromHeaderOf(address, fromName),
                tokenUri, sendUri, clock);
    }

    static String fromHeaderOf(String address, String fromName) {
        String name = fromName == null ? "" : fromName.trim().replace("\"", "");
        return name.isEmpty() ? address : "\"" + name + "\" <" + address + ">";
    }

    /** Checked, cleaned-up SMTP settings. */
    record SmtpSettings(String host, int port, String username, String password, boolean starttls, String fromHeader) {

        static SmtpSettings of(String host, int port, String username, String password, boolean starttls,
                               String from, String fromName) {
            host = host == null ? "" : host.trim();
            username = username == null ? "" : username.trim();
            // Gmail shows App Passwords as "abcd efgh ijkl mnop"; people paste them with the spaces
            password = password == null ? "" : password.replaceAll("\\s", "");
            if (host.isEmpty()) {
                throw new IllegalStateException("OPSPILOT_MAIL_MODE=smtp needs OPSPILOT_SMTP_HOST (e.g. smtp.gmail.com)");
            }
            if (username.isEmpty() || password.isEmpty()) {
                throw new IllegalStateException("OPSPILOT_MAIL_MODE=smtp needs OPSPILOT_SMTP_USERNAME and "
                        + "OPSPILOT_SMTP_PASSWORD (for Gmail: your Gmail address and a 16-letter App Password)");
            }
            // Gmail replaces any other From address with the account's own, so the account is the sensible default
            String address = from == null || from.isBlank() ? username : from.trim();
            if (!address.contains("@")) {
                throw new IllegalStateException("OPSPILOT_MAIL_FROM must be an email address, not '" + address + "'");
            }
            return new SmtpSettings(host, port, username, password, starttls, fromHeaderOf(address, fromName));
        }

        JavaMailSenderImpl mailSender() {
            JavaMailSenderImpl sender = new JavaMailSenderImpl();
            sender.setHost(host);
            sender.setPort(port);
            sender.setUsername(username);
            sender.setPassword(password);
            sender.setDefaultEncoding("UTF-8");
            Properties p = sender.getJavaMailProperties();
            p.put("mail.smtp.auth", "true");
            if (port == 465) {
                p.put("mail.smtp.ssl.enable", "true"); // port 465 = TLS from the first byte
            } else if (starttls) {
                p.put("mail.smtp.starttls.enable", "true");
                p.put("mail.smtp.starttls.required", "true"); // never send the password over plain text
            }
            p.put("mail.smtp.connectiontimeout", TIMEOUT_MS);
            p.put("mail.smtp.timeout", TIMEOUT_MS);
            p.put("mail.smtp.writetimeout", TIMEOUT_MS);
            return sender;
        }
    }

    /** "ravi@coolair.in" -> "r***@coolair.in": logs must not become a list of everyone's email address. */
    static String mask(String email) {
        int at = email.indexOf('@');
        return at <= 0 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
