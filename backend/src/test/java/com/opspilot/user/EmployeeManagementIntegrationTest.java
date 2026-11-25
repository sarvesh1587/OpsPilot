package com.opspilot.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;

/**
 * ADMIN manages employees. Two organizations exist in every test so we can prove CoolAir's staff can never
 * see or change LiftCo's users (and vice versa).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class EmployeeManagementIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private User priya;   // CoolAir ADMIN
    private User ravi;    // CoolAir MANAGER
    private User tara;    // CoolAir TECHNICIAN
    private User anu;     // LiftCo ADMIN
    private User lalit;   // LiftCo TECHNICIAN

    private String priyaToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD); // BCrypt is slow on purpose: hash once per test class
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));

        priya = user(coolAir, "priya@coolair.in", UserRole.ADMIN);
        ravi = user(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = user(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        anu = user(liftCo, "anu@liftco.in", UserRole.ADMIN);
        lalit = user(liftCo, "lalit@liftco.in", UserRole.TECHNICIAN);

        priyaToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "priya@coolair.in", PASSWORD);
    }

    // ---------------- invite ----------------

    @Test
    void adminInvitesTechnicianWhoCanThenSetPasswordAndLogIn() throws Exception {
        String body = mockMvc.perform(post("/api/v1/users").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(inviteJson("Sunil Verma", "Sunil@CoolAir.in", "TECHNICIAN")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.employee.email").value("sunil@coolair.in"))
                .andExpect(jsonPath("$.employee.status").value("INVITED"))
                .andExpect(jsonPath("$.employee.phone").value("+91-9000000000"))
                .andExpect(jsonPath("$.invitation.setupUrl", startsWith("http://localhost:5173/accept-invitation#token=")))
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(accept(tokenFrom(body))).andExpect(status().isNoContent());
        LoginHelper.bearerForTenantUser(mockMvc, "coolair", "sunil@coolair.in", PASSWORD);
    }

    @Test
    void cannotInviteCustomersOrDuplicates() throws Exception {
        mockMvc.perform(post("/api/v1/users").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(inviteJson("C", "c@x.in", "CUSTOMER")))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/users").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(inviteJson("T", "tara@coolair.in", "TECHNICIAN")))
                .andExpect(status().isConflict());
    }

    @Test
    void sameEmailCanBeInvitedInAnotherOrganization() throws Exception {
        // lalit@liftco.in exists in LiftCo; CoolAir may still invite that address (email unique per organization)
        mockMvc.perform(post("/api/v1/users").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(inviteJson("Lalit", "lalit@liftco.in", "TECHNICIAN")))
                .andExpect(status().isCreated());
    }

    // ---------------- who may do what ----------------

    @Test
    void managerCanReadButNotChangeAndTechnicianCanDoNeither() throws Exception {
        String managerToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        String technicianToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);

        mockMvc.perform(get("/api/v1/users").header("Authorization", managerToken)).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/users").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(inviteJson("X", "x@coolair.in", "TECHNICIAN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCESS_DENIED"));

        mockMvc.perform(get("/api/v1/users").header("Authorization", technicianToken))
                .andExpect(status().isForbidden());
    }

    @Test
    void superAdminCannotReachTenantEmployeeData() throws Exception {
        userRepository.save(User.createSuperAdmin("root@opspilot.dev", passwordHash, "Root"));
        String root = LoginHelper.bearerForSuperAdmin(mockMvc, "root@opspilot.dev", PASSWORD);

        mockMvc.perform(get("/api/v1/users").header("Authorization", root)).andExpect(status().isForbidden());
    }

    // ---------------- list ----------------

    @Test
    void listShowsOnlyOwnOrganizationAndSupportsFilters() throws Exception {
        mockMvc.perform(get("/api/v1/users").header("Authorization", priyaToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.content[?(@.email == 'lalit@liftco.in')]").isEmpty())
                .andExpect(jsonPath("$.content[0].fullName").value("priya")); // default sort fullName

        mockMvc.perform(get("/api/v1/users?role=TECHNICIAN").header("Authorization", priyaToken))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].email").value("tara@coolair.in"));

        mockMvc.perform(get("/api/v1/users?sort=passwordHash").header("Authorization", priyaToken))
                .andExpect(status().isBadRequest());
    }

    // ---------------- cross-tenant attempts ----------------

    @Test
    void anotherOrganizationsUserIsInvisibleAndUntouchable() throws Exception {
        String lalitPath = "/api/v1/users/" + lalit.getId();

        mockMvc.perform(get(lalitPath).header("Authorization", priyaToken))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"));
        mockMvc.perform(put(lalitPath).header("Authorization", priyaToken).contentType(MediaType.APPLICATION_JSON)
                        .content(updateJson("Hacked", "ADMIN", 0)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(lalitPath + "/disable").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());

        User unchanged = userRepository.findById(lalit.getId()).orElseThrow();
        assertThat(unchanged.getFullName()).isEqualTo("lalit");
        assertThat(unchanged.getRole()).isEqualTo(UserRole.TECHNICIAN);
        assertThat(unchanged.isActive()).isTrue();
    }

    // ---------------- update ----------------

    @Test
    void adminUpdatesProfileAndRoleWithOptimisticLocking() throws Exception {
        mockMvc.perform(put("/api/v1/users/" + tara.getId()).header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("Tara Singh", "MANAGER", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.fullName").value("Tara Singh"))
                .andExpect(jsonPath("$.role").value("MANAGER"))
                .andExpect(jsonPath("$.version").value(1));

        mockMvc.perform(put("/api/v1/users/" + tara.getId()).header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("Old view", "TECHNICIAN", 0)))
                .andExpect(status().isConflict());
    }

    @Test
    void adminCannotChangeOwnRole() throws Exception {
        mockMvc.perform(put("/api/v1/users/" + priya.getId()).header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("priya", "MANAGER", version(priya))))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.code").value("BUSINESS_RULE_VIOLATION"));
    }

    // ---------------- disable / enable ----------------

    @Test
    void disablingRevokesSessionsAndBlocksLoginUntilEnabled() throws Exception {
        Cookie taraSession = mockMvc.perform(login("tara@coolair.in")).andReturn().getResponse()
                .getCookie("opspilot_refresh");

        mockMvc.perform(post("/api/v1/users/" + tara.getId() + "/disable").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(versionJson(tara)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));

        mockMvc.perform(post("/api/v1/auth/refresh").cookie(taraSession)).andExpect(status().isUnauthorized());
        mockMvc.perform(login("tara@coolair.in")).andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/users/" + tara.getId() + "/enable").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(versionJson(tara)))
                .andExpect(status().isOk());
        mockMvc.perform(login("tara@coolair.in")).andExpect(status().isOk());
    }

    @Test
    void adminCannotDisableThemselves() throws Exception {
        mockMvc.perform(post("/api/v1/users/" + priya.getId() + "/disable").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(versionJson(priya)))
                .andExpect(status().isUnprocessableContent());
    }

    /**
     * Priya's account was disabled a moment ago, but her 15-minute access token is still valid. She tries to
     * disable the only remaining active ADMIN. The rule "keep at least one active ADMIN" must stop her.
     */
    @Test
    void organizationAlwaysKeepsAnActiveAdmin() throws Exception {
        User second = user(tenantRepository.findByCode("coolair").orElseThrow(), "second@coolair.in", UserRole.ADMIN);
        jdbc.update("UPDATE users SET status = 'DISABLED' WHERE id = ?", priya.getId());

        mockMvc.perform(post("/api/v1/users/" + second.getId() + "/disable").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("An organization must keep at least one active ADMIN"));

        mockMvc.perform(put("/api/v1/users/" + second.getId()).header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("second", "MANAGER", 0)))
                .andExpect(status().isUnprocessableContent());
    }

    // ---------------- resend invitation ----------------

    @Test
    void resendingInvitationInvalidatesTheOldLink() throws Exception {
        String first = mockMvc.perform(post("/api/v1/users").header("Authorization", priyaToken)
                        .contentType(MediaType.APPLICATION_JSON).content(inviteJson("Sunil", "sunil@coolair.in", "TECHNICIAN")))
                .andReturn().getResponse().getContentAsString();
        String sunilId = JsonPath.read(first, "$.employee.id");

        String second = mockMvc.perform(post("/api/v1/users/" + sunilId + "/invitation").header("Authorization", priyaToken))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(accept(tokenFrom(first))).andExpect(status().isBadRequest());
        mockMvc.perform(accept(tokenFrom(second))).andExpect(status().isNoContent());

        // already active now -> nothing to resend
        mockMvc.perform(post("/api/v1/users/" + sunilId + "/invitation").header("Authorization", priyaToken))
                .andExpect(status().isUnprocessableContent());
    }

    // ---------------- helpers ----------------

    private User user(Tenant tenant, String email, UserRole role) {
        String name = email.substring(0, email.indexOf('@'));
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash, name, role));
    }

    /** Logging in records lastLoginAt, which bumps @Version, so read the real current version. */
    private long version(User user) {
        return jdbc.queryForObject("SELECT version FROM users WHERE id = ?", Long.class, user.getId());
    }

    private String versionJson(User user) {
        return "{\"version\":" + version(user) + "}";
    }

    private static String inviteJson(String name, String email, String role) {
        return """
                {"fullName":"%s","email":"%s","phone":"+91-9000000000","role":"%s"}""".formatted(name, email, role);
    }

    private static String updateJson(String name, String role, long version) {
        return """
                {"fullName":"%s","phone":null,"role":"%s","version":%d}""".formatted(name, role, version);
    }

    private static RequestBuilder login(String email) {
        return post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"organizationCode\":\"coolair\",\"email\":\"%s\",\"password\":\"%s\"}"
                        .formatted(email, PASSWORD));
    }

    private static RequestBuilder accept(String token) {
        return post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(token, PASSWORD));
    }

    private static String tokenFrom(String body) {
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        return url.substring(url.indexOf("#token=") + "#token=".length());
    }
}
