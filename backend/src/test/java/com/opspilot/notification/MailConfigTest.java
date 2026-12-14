package com.opspilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/** The settings people type into .env: forgiving where it is safe, a plain message where it is not (D-083). */
class MailConfigTest {

    private final MailConfig config = new MailConfig();

    @Test
    void logModeIsTheDefaultAndNeedsNothing() {
        assertThat(config.emailSender("", "", "OpsPilot", "", 587, "", "", true, "", "", "").channel()).isEqualTo("LOG");
        assertThat(config.emailSender(" Log ", "", "OpsPilot", "", 587, "", "", true, "", "", "").channel()).isEqualTo("LOG");
    }

    @Test
    void smtpModeRefusesToStartWithoutLogin() {
        assertThatThrownBy(() -> config.emailSender("smtp", "", "OpsPilot", "smtp.gmail.com", 587, "", "", true, "", "", ""))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("OPSPILOT_SMTP_PASSWORD");
        assertThatThrownBy(() -> config.emailSender("smpt", "", "OpsPilot", "smtp.gmail.com", 587, "a@b.c", "x", true, "", "", ""))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("'log', 'smtp' or 'gmail-api'");
    }

    @Test
    void gmailStyleSettingsAreCleanedUp() {
        var s = MailConfig.SmtpSettings.of(" smtp.gmail.com ", 587, " me@gmail.com ", "abcd efgh ijkl mnop", true, "",
                "Cool Air");
        assertThat(s.password()).isEqualTo("abcdefghijklmnop");
        assertThat(s.fromHeader()).isEqualTo("\"Cool Air\" <me@gmail.com>");
        var props = s.mailSender().getJavaMailProperties();
        assertThat(props.getProperty("mail.smtp.starttls.required")).isEqualTo("true");
        assertThat(props.getProperty("mail.smtp.timeout")).isEqualTo(MailConfig.TIMEOUT_MS);
    }

    @Test
    void port465UsesTlsFromTheStart() {
        var props = MailConfig.SmtpSettings.of("smtp.resend.com", 465, "resend", "re_x", true, "a@b.in", "")
                .mailSender().getJavaMailProperties();
        assertThat(props.getProperty("mail.smtp.ssl.enable")).isEqualTo("true");
        assertThat(props.getProperty("mail.smtp.starttls.enable")).isNull();
    }

    @Test
    void gmailApiModeRefusesToStartWithoutItsSettings() {
        assertThatThrownBy(() -> config.emailSender("gmail-api", "me@gmail.com", "OpsPilot", "", 587, "", "", true,
                "id", "secret", " "))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("OPSPILOT_GMAIL_REFRESH_TOKEN");
        assertThatThrownBy(() -> config.emailSender("gmail-api", "", "OpsPilot", "", 587, "", "", true,
                "id", "secret", "refresh"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("OPSPILOT_MAIL_FROM");
        assertThat(config.emailSender("gmail-api", "me@gmail.com", "OpsPilot", "", 587, "", "", true,
                "id", "secret", "refresh").channel()).isEqualTo("GMAIL");
    }
}
