package com.opspilot.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.cookie;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.notification.EmailDispatcher;
import com.opspilot.notification.EmailSender;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** Milestone 35: forgot password (D-072), change password, company self-signup (D-073). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, PasswordResetIntegrationTest.FakeMail.class})
class PasswordResetIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String NEW_PASSWORD = "a-brand-new-passphrase";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EmailDispatcher dispatcher;
    @Autowired private FakeSender sender;

    private String passwordHash;
    private UUID asha;

    @TestConfiguration
    static class FakeMail {
        @Bean
        @Primary
        FakeSender fakeSender() {
            return new FakeSender();
        }
    }

    static class FakeSender implements EmailSender {
        final ConcurrentLinkedQueue<String> sent = new ConcurrentLinkedQueue<>();

        @Override
        public String channel() {
            return "LOG";
        }

        @Override
        public void send(String to, String subject, String body) {
            sent.add(to + "|" + subject + "|" + body);
        }
    }

    @BeforeEach
    void setUp() {
        jdbc.execute("TRUNCATE email_outbox, notifications, password_reset_tokens, user_invitations, refresh_tokens, "
                + "users, tenants CASCADE");
        sender.sent.clear();
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        asha = staff(coolAir, "asha@example.in", UserRole.ADMIN);
        // the same person also works for another organization, with the same email and her own password there
        staff(liftCo, "asha@example.in", UserRole.TECHNICIAN);
    }

    // ---------------- forgot password ----------------

    @Test
    void resetLinkWorksOnceChangesOnlyThatAccountAndSignsOutOtherSessions() throws Exception {
        login("coolair", PASSWORD); // a session on another device
        assertThat(openSessions(asha)).isEqualTo(1);

        requestReset("coolair", "asha@example.in").andExpect(status().isAccepted());
        // the stored email only has a placeholder: no token in the database outside its hash
        String stored = jdbc.queryForObject("SELECT body FROM email_outbox WHERE kind = 'PASSWORD_RESET'", String.class);
        assertThat(stored).contains("{{SETUP_LINK}}").doesNotContain("#token=");

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        String token = tokenFromEmail();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM password_reset_tokens WHERE token_hash = ?", Integer.class,
                token)).isZero();

        confirm(token, NEW_PASSWORD).andExpect(status().isNoContent());
        login("coolair", NEW_PASSWORD);
        loginFails("coolair", PASSWORD);
        assertThat(openSessions(asha)).isEqualTo(1); // the old one is revoked, only the new login above is open
        // the other organization's account with the same email keeps its own password
        login("liftco", PASSWORD);

        confirm(token, "yet-another-passphrase").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_RESET_INVALID"));
    }

    @Test
    void requestNeverRevealsWhetherAnAccountExists() throws Exception {
        requestReset("coolair", "nobody@example.in").andExpect(status().isAccepted());
        requestReset("no-such-org", "asha@example.in").andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class)).isZero();

        jdbc.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", asha);
        requestReset("coolair", "asha@example.in").andExpect(status().isAccepted());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class)).isZero();
    }

    @Test
    void pressingSendAgainDoesNotFloodTheInbox() throws Exception {
        for (int i = 0; i < 4; i++) {
            requestReset("coolair", "asha@example.in").andExpect(status().isAccepted());
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox WHERE kind = 'PASSWORD_RESET'",
                Integer.class)).isEqualTo(1);
    }

    @Test
    void expiredAndReplacedLinksAreRefused() throws Exception {
        requestReset("coolair", "asha@example.in");
        dispatcher.dispatchDue();
        String first = tokenFromEmail();

        // a second email (after the resend gap) replaces the first link
        jdbc.update("UPDATE email_outbox SET created_at = created_at - interval '5 minutes'");
        sender.sent.clear();
        requestReset("coolair", "asha@example.in");
        dispatcher.dispatchDue();
        String second = tokenFromEmail();
        confirm(first, NEW_PASSWORD).andExpect(status().isBadRequest());

        jdbc.update("UPDATE password_reset_tokens SET created_at = now() - interval '2 hours', expires_at = now() - interval '1 hour'");
        confirm(second, NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_RESET_INVALID"));
        login("coolair", PASSWORD);
    }

    @Test
    void newPasswordMustFollowThePolicy() throws Exception {
        requestReset("coolair", "asha@example.in");
        dispatcher.dispatchDue();
        confirm(tokenFromEmail(), "short").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
    }

    // ---------------- change password ----------------

    @Test
    void changePasswordNeedsTheCurrentOneAndKeepsOnlyThisSession() throws Exception {
        login("coolair", PASSWORD);
        String token = login("coolair", PASSWORD);
        assertThat(openSessions(asha)).isEqualTo(2);

        change(token, "wrong-password-here", NEW_PASSWORD).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("WRONG_PASSWORD"));
        change(token, PASSWORD, "short").andExpect(status().isBadRequest());

        change(token, PASSWORD, NEW_PASSWORD).andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(cookie().exists(RefreshTokenCookies.NAME));
        assertThat(openSessions(asha)).isEqualTo(1);
        loginFails("coolair", PASSWORD);
        login("coolair", NEW_PASSWORD);

        mockMvc.perform(post("/api/v1/auth/password").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"currentPassword\":\"x\",\"newPassword\":\"%s\"}".formatted(NEW_PASSWORD)))
                .andExpect(status().isUnauthorized());
    }

    // ---------------- self-signup ----------------

    @Test
    void companyCanSignUpAndTheSetupLinkOnlyTravelsByEmail() throws Exception {
        codeAvailable("Cool-Breeze").andExpect(jsonPath("$.code").value("cool-breeze"))
                .andExpect(jsonPath("$.available").value(true));
        codeAvailable("coolair").andExpect(jsonPath("$.available").value(false));
        codeAvailable("admin").andExpect(jsonPath("$.available").value(false));
        codeAvailable("a").andExpect(jsonPath("$.available").value(false));

        String response = signup("Cool-Breeze", "dev@breeze.in").andExpect(status().isAccepted())
                .andExpect(jsonPath("$.code").value("cool-breeze"))
                .andReturn().getResponse().getContentAsString();
        assertThat(response).doesNotContain("token").doesNotContain("setupUrl");
        codeAvailable("cool-breeze").andExpect(jsonPath("$.available").value(false));

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        String email = sender.sent.peek();
        assertThat(email).startsWith("dev@breeze.in|");
        String raw = email.substring(email.indexOf("#token=") + 7).lines().findFirst().orElseThrow().trim();
        mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(raw, PASSWORD)))
                .andExpect(status().isNoContent());
        String admin = LoginHelper.bearerForTenantUser(mockMvc, "cool-breeze", "dev@breeze.in", PASSWORD);
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", admin))
                .andExpect(jsonPath("$.role").value("ADMIN"));
        // a brand-new organization sees none of another organization's people
        mockMvc.perform(get("/api/v1/users").header("Authorization", admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));
    }

    @Test
    void signupRefusesTakenReservedAndMalformedCodes() throws Exception {
        signup("coolair", "x@y.in").andExpect(status().isConflict());
        signup("platform", "x@y.in").andExpect(status().isConflict());
        signup("-bad-", "x@y.in").andExpect(status().isBadRequest());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM tenants", Integer.class)).isEqualTo(2);
    }

    // ---------------- helpers ----------------

    private UUID staff(Tenant tenant, String email, UserRole role) {
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash, "Asha", role)).getId();
    }

    private String login(String org, String password) throws Exception {
        return LoginHelper.bearerForTenantUser(mockMvc, org, "asha@example.in", password);
    }

    private void loginFails(String org, String password) throws Exception {
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(
                        "{\"organizationCode\":\"%s\",\"email\":\"asha@example.in\",\"password\":\"%s\"}"
                                .formatted(org, password)))
                .andExpect(status().isUnauthorized());
    }

    private int openSessions(UUID user) {
        return jdbc.queryForObject("SELECT count(*) FROM refresh_tokens WHERE user_id = ? AND revoked_at IS NULL",
                Integer.class, user);
    }

    private ResultActions requestReset(String org, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/password-reset").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationCode\":\"%s\",\"email\":\"%s\"}".formatted(org, email)));
    }

    private ResultActions confirm(String token, String password) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/password-reset/confirm").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password)));
    }

    private ResultActions change(String bearer, String current, String next) throws Exception {
        return mockMvc.perform(post("/api/v1/auth/password").header("Authorization", bearer)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\":\"%s\",\"newPassword\":\"%s\"}".formatted(current, next)));
    }

    private ResultActions codeAvailable(String code) throws Exception {
        return mockMvc.perform(get("/api/v1/signup/code-available").param("code", code)).andExpect(status().isOk());
    }

    private ResultActions signup(String code, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/signup").contentType(MediaType.APPLICATION_JSON).content("""
                {"organizationName":"Breeze","code":"%s","timeZone":"Asia/Kolkata","fullName":"Dev","email":"%s"}"""
                .formatted(code, email)));
    }

    private String tokenFromEmail() {
        String body = sender.sent.stream().reduce((a, b) -> b).orElseThrow();
        return body.substring(body.indexOf("#token=") + 7).lines().findFirst().orElseThrow().trim();
    }
}
