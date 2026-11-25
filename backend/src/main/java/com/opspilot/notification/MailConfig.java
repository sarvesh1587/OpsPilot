package com.opspilot.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Which EmailSender runs is chosen by configuration, never by code changes:
 * opspilot.mail.mode=log (default) only logs a masked address and the subject, never the body;
 * opspilot.mail.mode=smtp sends through Spring Mail (host/user/password from SPRING_MAIL_* environment variables).
 */
@Configuration
@EnableScheduling
class MailConfig {

    private static final Logger log = LoggerFactory.getLogger(MailConfig.class);

    @Bean
    @ConditionalOnProperty(name = "opspilot.mail.mode", havingValue = "log", matchIfMissing = true)
    EmailSender logEmailSender() {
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

    @Bean
    @ConditionalOnProperty(name = "opspilot.mail.mode", havingValue = "smtp")
    EmailSender smtpEmailSender(JavaMailSender mailSender, @Value("${opspilot.mail.from}") String from) {
        return new EmailSender() {
            @Override
            public String channel() {
                return "SMTP";
            }

            @Override
            public void send(String to, String subject, String body) {
                SimpleMailMessage message = new SimpleMailMessage();
                message.setFrom(from);
                message.setTo(to);
                message.setSubject(subject);
                message.setText(body);
                mailSender.send(message);
            }
        };
    }

    /** "ravi@coolair.in" -> "r***@coolair.in": logs must not become a list of everyone's email address. */
    static String mask(String email) {
        int at = email.indexOf('@');
        return at <= 0 ? "***" : email.charAt(0) + "***" + email.substring(at);
    }
}
