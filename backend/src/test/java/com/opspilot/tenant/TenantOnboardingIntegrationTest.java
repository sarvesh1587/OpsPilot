package com.opspilot.tenant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;
import com.opspilot.user.UserStatus;

/**
 * Organization onboarding end to end:
 * SUPER_ADMIN creates org -> gets setup link -> new ADMIN sets password -> ADMIN logs in.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class TenantOnboardingIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String superAdmin;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE user_invitations, refresh_tokens, users, tenants CASCADE");
        userRepository.save(User.createSuperAdmin("root@opspilot.dev", passwordEncoder.encode(PASSWORD), "Root"));
        superAdmin = LoginHelper.bearerForSuperAdmin(mockMvc, "root@opspilot.dev", PASSWORD);
    }

    @Test
    void createsOrganizationWithInvitedAdminAndOneTimeSetupLink() throws Exception {
        Instant before = Instant.now();

        String body = mockMvc.perform(createTenant("CoolAir", "Priya@CoolAir.in", "Asia/Kolkata"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", startsWith("/api/v1/platform/tenants/")))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.tenant.code").value("coolair"))
                .andExpect(jsonPath("$.tenant.status").value("ACTIVE"))
                .andExpect(jsonPath("$.adminInvitation.email").value("priya@coolair.in"))
                .andExpect(jsonPath("$.adminInvitation.setupUrl",
                        startsWith("http://localhost:5173/accept-invitation#token=")))
                .andReturn().getResponse().getContentAsString();

        UUID tenantId = UUID.fromString(JsonPath.read(body, "$.tenant.id"));
        User admin = userRepository.findByTenantIdAndEmail(tenantId, "priya@coolair.in").orElseThrow();
        assertThat(admin.getRole()).isEqualTo(UserRole.ADMIN);
        assertThat(admin.getStatus()).isEqualTo(UserStatus.INVITED);
        assertThat(admin.getPasswordHash()).isNull();

        Instant expiresAt = Instant.parse(JsonPath.read(body, "$.adminInvitation.expiresAt"));
        assertThat(Duration.between(before, expiresAt)).isBetween(Duration.ofHours(71), Duration.ofHours(73));

        // only the hash is stored, never the raw token
        String rawToken = tokenFrom(body);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_invitations WHERE token_hash = ?",
                Integer.class, rawToken)).isZero();
    }

    @Test
    void invitedAdminCanLogInOnlyAfterAcceptingAndLinkWorksOnce() throws Exception {
        String token = tokenFrom(mockMvc.perform(createTenant("coolair", "priya@coolair.in", "Asia/Kolkata"))
                .andReturn().getResponse().getContentAsString());

        mockMvc.perform(login("coolair", "priya@coolair.in", PASSWORD)).andExpect(status().isUnauthorized());

        mockMvc.perform(accept(token, PASSWORD)).andExpect(status().isNoContent());
        mockMvc.perform(login("coolair", "priya@coolair.in", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role").value("ADMIN"));

        // second use of the same link: someone else must not be able to reset the password
        mockMvc.perform(accept(token, "another-password-123"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));
    }

    @Test
    void expiredOrUnknownLinksAreRejected() throws Exception {
        String token = tokenFrom(mockMvc.perform(createTenant("coolair", "priya@coolair.in", "Asia/Kolkata"))
                .andReturn().getResponse().getContentAsString());
        jdbc.update("UPDATE user_invitations SET expires_at = now() - interval '1 minute'");

        mockMvc.perform(accept(token, PASSWORD))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));
        mockMvc.perform(accept("made-up-token", PASSWORD))
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));
    }

    @Test
    void shortPasswordIsRejectedAndLinkStaysUsable() throws Exception {
        String token = tokenFrom(mockMvc.perform(createTenant("coolair", "priya@coolair.in", "Asia/Kolkata"))
                .andReturn().getResponse().getContentAsString());

        mockMvc.perform(accept(token, "short"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].field").value("password"));
        mockMvc.perform(accept(token, PASSWORD)).andExpect(status().isNoContent());
    }

    @Test
    void duplicateCodeIs409AndNothingIsHalfCreated() throws Exception {
        mockMvc.perform(createTenant("coolair", "priya@coolair.in", "Asia/Kolkata")).andExpect(status().isCreated());

        mockMvc.perform(createTenant("COOLAIR", "other@coolair.in", "Asia/Kolkata"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("coolair")));

        assertThat(tenantRepository.count()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = 'other@coolair.in'", Integer.class))
                .isZero();
    }

    @Test
    void invalidInputGivesFieldErrors() throws Exception {
        mockMvc.perform(createTenant("-bad_code-", "not-an-email", "Mars/Olympus"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors[?(@.field == 'code')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'timeZone')]").exists())
                .andExpect(jsonPath("$.errors[?(@.field == 'admin.email')]").exists());
    }

    @Test
    void tenantAdminCannotCreateOrganizations() throws Exception {
        String token = tokenFrom(mockMvc.perform(createTenant("coolair", "priya@coolair.in", "Asia/Kolkata"))
                .andReturn().getResponse().getContentAsString());
        mockMvc.perform(accept(token, PASSWORD));
        String tenantAdmin = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "priya@coolair.in", PASSWORD);

        mockMvc.perform(post("/api/v1/platform/tenants").header("Authorization", tenantAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(tenantJson("liftco", "x@liftco.in", "UTC")))
                .andExpect(status().isForbidden());
    }

    /**
     * Database-level cross-tenant protection: even raw SQL that bypasses all Java code cannot create an
     * invitation in tenant B for a user of tenant A, because of the composite FK (tenant_id, user_id).
     */
    @Test
    void compositeForeignKeyBlocksCrossTenantInvitation() throws Exception {
        String coolAir = JsonPath.read(mockMvc.perform(createTenant("coolair", "priya@coolair.in", "Asia/Kolkata"))
                .andReturn().getResponse().getContentAsString(), "$.tenant.id");
        String liftCo = JsonPath.read(mockMvc.perform(createTenant("liftco", "anu@liftco.in", "Asia/Kolkata"))
                .andReturn().getResponse().getContentAsString(), "$.tenant.id");
        UUID priyaId = userRepository.findByTenantIdAndEmail(UUID.fromString(coolAir), "priya@coolair.in")
                .orElseThrow().getId();

        assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO user_invitations (id, tenant_id, user_id, token_hash, expires_at, created_at)
                        VALUES (gen_random_uuid(), ?, ?, 'x', now() + interval '1 day', now())""",
                UUID.fromString(liftCo), priyaId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_user_invitations_user");
    }

    // ---------- helpers ----------

    private RequestBuilder createTenant(String code, String adminEmail, String timeZone) {
        return post("/api/v1/platform/tenants").header("Authorization", superAdmin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(tenantJson(code, adminEmail, timeZone));
    }

    private static String tenantJson(String code, String adminEmail, String timeZone) {
        return """
                {"code":"%s","name":"Org %s","timeZone":"%s","contactEmail":"office@example.com",
                 "admin":{"fullName":"First Admin","email":"%s"}}""".formatted(code, code, timeZone, adminEmail);
    }

    private static RequestBuilder accept(String token, String password) {
        return post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, password));
    }

    private static RequestBuilder login(String org, String email, String password) {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationCode\":\"%s\",\"email\":\"%s\",\"password\":\"%s\"}"
                        .formatted(org, email, password));
    }

    private static String tokenFrom(String responseBody) {
        String url = JsonPath.read(responseBody, "$.adminInvitation.setupUrl");
        return url.substring(url.indexOf("#token=") + "#token=".length());
    }
}
