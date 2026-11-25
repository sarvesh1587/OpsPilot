package com.opspilot.customer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import jakarta.servlet.http.Cookie;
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
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * Customers and customer logins. Two organizations (CoolAir, LiftCo) and two CoolAir customers (Hotel Taj,
 * Sharma household), so every test can attempt both cross-tenant and cross-customer access.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class CustomerManagementIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private Tenant coolAir;
    private Tenant liftCo;
    private String managerToken;   // CoolAir MANAGER
    private String liftCoAdminToken;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);

        managerToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        liftCoAdminToken = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);
    }

    // ---------------- customers ----------------

    @Test
    void managerCreatesListsAndSearchesCustomers() throws Exception {
        mockMvc.perform(post("/api/v1/customers").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(customerJson("BUSINESS", "Hotel Taj", "Ops@HotelTaj.in", "in")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", org.hamcrest.Matchers.startsWith("/api/v1/customers/")))
                .andExpect(jsonPath("$.email").value("ops@hoteltaj.in"))
                .andExpect(jsonPath("$.countryCode").value("IN"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.version").value(0));
        createCustomer(managerToken, "INDIVIDUAL", "Sharma household");
        createCustomer(managerToken, "INDIVIDUAL", "Rahul 50% Traders");

        mockMvc.perform(get("/api/v1/customers").header("Authorization", managerToken))
                .andExpect(jsonPath("$.page.totalElements").value(3))
                .andExpect(jsonPath("$.content[0].name").value("Hotel Taj"));
        mockMvc.perform(get("/api/v1/customers?q=SHARMA").header("Authorization", managerToken))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].name").value("Sharma household"));
        // "%" is searched literally: only "Rahul 50% Traders" matches (unescaped, "%" would match all 3)
        mockMvc.perform(get("/api/v1/customers").param("q", "%").header("Authorization", managerToken))
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(get("/api/v1/customers?type=BUSINESS").header("Authorization", managerToken))
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(get("/api/v1/customers?sort=notes").header("Authorization", managerToken))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidCustomerIsRejectedWithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/customers").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(customerJson("BUSINESS", " ", "not-an-email", "IND")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @Test
    void technicianAndCustomerLoginsCannotManageCustomers() throws Exception {
        String technician = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        mockMvc.perform(get("/api/v1/customers").header("Authorization", technician)).andExpect(status().isForbidden());

        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        String customerLogin = activeCustomerLogin(taj, "gm@hoteltaj.in");
        mockMvc.perform(get("/api/v1/customers").header("Authorization", customerLogin))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/users").header("Authorization", customerLogin))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateUsesOptimisticLocking() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");

        mockMvc.perform(put("/api/v1/customers/" + taj).header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("Taj Hotels Ltd", 0)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Taj Hotels Ltd"))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(put("/api/v1/customers/" + taj).header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("Stale edit", 0)))
                .andExpect(status().isConflict());
    }

    // ---------------- cross-tenant ----------------

    @Test
    void anotherOrganizationsCustomerIsInvisibleAndUntouchable() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        String path = "/api/v1/customers/" + taj;

        mockMvc.perform(get("/api/v1/customers").header("Authorization", liftCoAdminToken))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get(path).header("Authorization", liftCoAdminToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(put(path).header("Authorization", liftCoAdminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(updateJson("Hacked", 0)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(path + "/deactivate").header("Authorization", liftCoAdminToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post(path + "/logins").header("Authorization", liftCoAdminToken)
                        .contentType(MediaType.APPLICATION_JSON).content(loginJson("x@liftco.in")))
                .andExpect(status().isNotFound());
        mockMvc.perform(get(path + "/logins").header("Authorization", liftCoAdminToken))
                .andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT name || '/' || status FROM customers WHERE id = ?::uuid",
                String.class, taj)).isEqualTo("Hotel Taj/ACTIVE");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM users WHERE email = 'x@liftco.in'", Integer.class))
                .isZero();
    }

    /** Even if Java code had a bug, PostgreSQL refuses to link a LiftCo login to a CoolAir customer. */
    @Test
    void databaseRejectsLinkingLoginToCustomerOfAnotherOrganization() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        UUID liftCoUser = userRepository.findAll().stream()
                .filter(u -> "anu@liftco.in".equals(u.getEmail())).findFirst().orElseThrow().getId();

        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO customer_users (user_id, tenant_id, customer_id, created_at) VALUES (?, ?, ?::uuid, ?)",
                liftCoUser, coolAir.getId(), taj, Timestamp.from(Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_customer_users_user");
    }

    // ---------------- customer logins + portal ----------------

    @Test
    void invitedCustomerLoginSeesOnlyTheirOwnCustomer() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        createCustomer(managerToken, "INDIVIDUAL", "Sharma household");

        String body = mockMvc.perform(post("/api/v1/customers/" + taj + "/logins").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(loginJson("GM@HotelTaj.in")))
                .andExpect(status().isCreated())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.login.email").value("gm@hoteltaj.in"))
                .andExpect(jsonPath("$.login.status").value("INVITED"))
                .andReturn().getResponse().getContentAsString();

        mockMvc.perform(accept(tokenFrom(body))).andExpect(status().isNoContent());
        String gm = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "gm@hoteltaj.in", PASSWORD);

        mockMvc.perform(get("/api/v1/portal/customer").header("Authorization", gm))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(taj))
                .andExpect(jsonPath("$.name").value("Hotel Taj"))
                .andExpect(jsonPath("$.notes").doesNotExist());
        mockMvc.perform(get("/api/v1/auth/me").header("Authorization", gm))
                .andExpect(jsonPath("$.role").value("CUSTOMER"));

        // staff don't have a portal
        mockMvc.perform(get("/api/v1/portal/customer").header("Authorization", managerToken))
                .andExpect(status().isForbidden());
        // customer logins are not employees: invisible in /users
        String gmId = JsonPath.read(body, "$.login.id");
        String admin = adminToken();
        mockMvc.perform(get("/api/v1/users/" + gmId).header("Authorization", admin)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/customers/" + taj + "/logins").header("Authorization", managerToken))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].status").value("ACTIVE"));
    }

    @Test
    void loginOfOneCustomerCannotBeChangedThroughAnotherCustomer() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        String sharma = createCustomer(managerToken, "INDIVIDUAL", "Sharma household");
        String body = inviteLogin(taj, "gm@hoteltaj.in");
        String gmId = JsonPath.read(body, "$.login.id");

        mockMvc.perform(post("/api/v1/customers/" + sharma + "/logins/" + gmId + "/invitation")
                        .header("Authorization", managerToken))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/customers/" + sharma + "/logins/" + gmId + "/disable")
                        .header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());
        // and an employee id can't be managed as a customer login
        String raviId = JsonPath.read(mockMvc.perform(get("/api/v1/auth/me").header("Authorization", managerToken))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(post("/api/v1/customers/" + taj + "/logins/" + raviId + "/disable")
                        .header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());
    }

    @Test
    void loginEmailMustBeUniqueInsideTheOrganization() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        mockMvc.perform(post("/api/v1/customers/" + taj + "/logins").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(loginJson("tara@coolair.in")))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM customer_users", Integer.class)).isZero();
    }

    @Test
    void disablingALoginRevokesItsSessions() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        String gmId = JsonPath.read(inviteAndAccept(taj, "gm@hoteltaj.in"), "$.login.id");
        Cookie session = mockMvc.perform(login("gm@hoteltaj.in")).andReturn().getResponse().getCookie("opspilot_refresh");

        mockMvc.perform(post("/api/v1/customers/" + taj + "/logins/" + gmId + "/disable")
                        .header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(versionJson(gmId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DISABLED"));
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
        mockMvc.perform(login("gm@hoteltaj.in")).andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/customers/" + taj + "/logins/" + gmId + "/enable")
                        .header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(versionJson(gmId)))
                .andExpect(status().isOk());
        mockMvc.perform(login("gm@hoteltaj.in")).andExpect(status().isOk());
    }

    @Test
    void deactivatingCustomerLocksOutAllItsLogins() throws Exception {
        String taj = createCustomer(managerToken, "BUSINESS", "Hotel Taj");
        String gmId = JsonPath.read(inviteAndAccept(taj, "gm@hoteltaj.in"), "$.login.id");
        String pendingInvite = inviteLogin(taj, "accounts@hoteltaj.in");
        Cookie session = mockMvc.perform(login("gm@hoteltaj.in")).andReturn().getResponse().getCookie("opspilot_refresh");

        mockMvc.perform(post("/api/v1/customers/" + taj + "/deactivate").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));

        mockMvc.perform(login("gm@hoteltaj.in")).andExpect(status().isUnauthorized());
        mockMvc.perform(post("/api/v1/auth/refresh").cookie(session)).andExpect(status().isUnauthorized());
        mockMvc.perform(accept(tokenFrom(pendingInvite))).andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/customers/" + taj + "/logins").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(loginJson("new@hoteltaj.in")))
                .andExpect(status().isUnprocessableContent());

        // reactivating the customer does NOT silently re-enable logins
        mockMvc.perform(post("/api/v1/customers/" + taj + "/activate").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/customers/" + taj + "/logins").header("Authorization", managerToken))
                .andExpect(jsonPath("$[?(@.id == '" + gmId + "')].status").value("DISABLED"));
    }

    // ---------------- helpers ----------------

    private void staff(Tenant tenant, String email, UserRole role) {
        String name = email.substring(0, email.indexOf('@'));
        userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash, name, role));
    }

    private String adminToken() throws Exception {
        staff(coolAir, "priya@coolair.in", UserRole.ADMIN);
        return LoginHelper.bearerForTenantUser(mockMvc, "coolair", "priya@coolair.in", PASSWORD);
    }

    private String createCustomer(String token, String type, String name) throws Exception {
        String body = mockMvc.perform(post("/api/v1/customers").header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content(customerJson(type, name, null, null)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.id");
    }

    private String inviteLogin(String customerId, String email) throws Exception {
        return mockMvc.perform(post("/api/v1/customers/" + customerId + "/logins").header("Authorization", managerToken)
                        .contentType(MediaType.APPLICATION_JSON).content(loginJson(email)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
    }

    private String inviteAndAccept(String customerId, String email) throws Exception {
        String body = inviteLogin(customerId, email);
        mockMvc.perform(accept(tokenFrom(body))).andExpect(status().isNoContent());
        return body;
    }

    private String activeCustomerLogin(String customerId, String email) throws Exception {
        inviteAndAccept(customerId, email);
        return LoginHelper.bearerForTenantUser(mockMvc, "coolair", email, PASSWORD);
    }

    /** Logging in bumps a user's version (lastLoginAt), so read the current one. */
    private String versionJson(String userId) {
        Long version = jdbc.queryForObject("SELECT version FROM users WHERE id = ?::uuid", Long.class, userId);
        return "{\"version\":" + version + "}";
    }

    private static String customerJson(String type, String name, String email, String countryCode) {
        return """
                {"type":"%s","name":"%s","email":%s,"phone":"+91-9811111111","addressLine1":"1 MG Road",
                 "city":"Pune","state":"MH","postalCode":"411001","countryCode":%s,"notes":"Gate code 1234"}"""
                .formatted(type, name, quote(email), quote(countryCode));
    }

    private static String updateJson(String name, long version) {
        return """
                {"type":"BUSINESS","name":"%s","city":"Mumbai","version":%d}""".formatted(name, version);
    }

    private static String loginJson(String email) {
        return """
                {"fullName":"General Manager","email":"%s","phone":"+91-9822222222"}""".formatted(email);
    }

    private static String quote(String value) {
        return value == null ? "null" : "\"" + value + "\"";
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
