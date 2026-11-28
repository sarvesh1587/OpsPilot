package com.opspilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.io.UncheckedIOException;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.context.annotation.Import;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** opspilot.mail.mode=smtp end to end: the app logs in to an SMTP server and real messages arrive there (D-083). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SmtpDeliveryIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final FakeSmtpServer SMTP = start();

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EmailDispatcher dispatcher;

    private String admin;

    private static FakeSmtpServer start() {
        try {
            return new FakeSmtpServer("abcdefghijklmnop");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    @DynamicPropertySource
    static void smtp(DynamicPropertyRegistry r) {
        r.add("opspilot.mail.mode", () -> "SMTP"); // any letter case
        r.add("opspilot.mail.smtp.host", () -> "127.0.0.1");
        r.add("opspilot.mail.smtp.port", SMTP::port);
        r.add("opspilot.mail.smtp.username", () -> "coolair.office@gmail.com");
        r.add("opspilot.mail.smtp.password", () -> "abcd efgh ijkl mnop"); // pasted with Gmail's spaces
        r.add("opspilot.mail.smtp.starttls", () -> "false");
        r.add("opspilot.mail.from", () -> "");
    }

    @AfterAll
    static void stop() throws IOException {
        SMTP.close();
    }

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE email_outbox, notifications, user_invitations, refresh_tokens, customer_users, "
                + "customers, users, tenants CASCADE");
        SMTP.messages.clear();
        SMTP.acceptedPassword = "abcdefghijklmnop";
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        userRepository.save(User.createTenantUser(coolAir.getId(), "asha@coolair.in",
                passwordEncoder.encode(PASSWORD), "Asha Rao", UserRole.ADMIN));
        admin = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "asha@coolair.in", PASSWORD);
    }

    @Test
    void adminSeesSmtpModeAndTestEmailArrivesFromTheGmailAccount() throws Exception {
        mockMvc.perform(get("/api/v1/email-outbox/settings").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.mode").value("SMTP"));

        mockMvc.perform(post("/api/v1/email-outbox/test").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("SMTP"))
                .andExpect(jsonPath("$.sentTo").value("asha@coolair.in"));

        assertThat(SMTP.messages).hasSize(1);
        FakeSmtpServer.Received m = SMTP.messages.peek();
        assertThat(m.login()).isEqualTo("coolair.office@gmail.com");
        assertThat(m.from()).isEqualTo("<coolair.office@gmail.com>");
        assertThat(m.to()).isEqualTo("<asha@coolair.in>");
        assertThat(m.data()).contains("From: OpsPilot <coolair.office@gmail.com>")
                .contains("Subject: OpsPilot test email").contains("Hello Asha Rao");
    }

    @Test
    void invitationIsReallyDeliveredWithAWorkingSetupLink() throws Exception {
        mockMvc.perform(post("/api/v1/users").header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"fullName":"Sunil Verma","email":"sunil@coolair.in","phone":"+91-9000000000","role":"TECHNICIAN"}"""))
                .andExpect(status().isCreated());

        dispatcher.dispatchDue();

        assertThat(SMTP.messages).hasSize(1);
        FakeSmtpServer.Received m = SMTP.messages.peek();
        assertThat(m.to()).isEqualTo("<sunil@coolair.in>");
        // quoted-printable may wrap long lines with "=" at the end; join them back before looking for the link
        assertThat(m.data().replace("=\n", "")).contains("/accept-invitation#token=");
        assertThat(jdbc.queryForObject("SELECT sent_via FROM email_outbox", String.class)).isEqualTo("SMTP");
    }

    @Test
    void testEmailCanGoToATypedAddressButOnlyAValidOne() throws Exception {
        mockMvc.perform(post("/api/v1/email-outbox/test").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"owner@example.com\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.sentTo").value("owner@example.com"));
        assertThat(SMTP.messages.peek().to()).isEqualTo("<owner@example.com>");

        mockMvc.perform(post("/api/v1/email-outbox/test").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"to\":\"not-an-email\"}"))
                .andExpect(status().isBadRequest());
        assertThat(SMTP.messages).hasSize(1);
    }

    @Test
    void wrongPasswordIsExplainedOnScreen() throws Exception {
        SMTP.acceptedPassword = "something-else";

        mockMvc.perform(post("/api/v1/email-outbox/test").header("Authorization", admin))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("App Password")));
        assertThat(SMTP.messages).isEmpty();
    }
}
