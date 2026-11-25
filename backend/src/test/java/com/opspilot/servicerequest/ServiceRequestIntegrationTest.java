package com.opspilot.servicerequest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * Service requests. CoolAir: customers Hotel Taj (GM can log in) and Sharma household (Mrs Sharma can log in).
 * LiftCo: its own admin and customer. Tests cover the state machine, numbering and every isolation boundary.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ServiceRequestIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;        // CoolAir MANAGER
    private String liftCoAdmin;
    private String taj;
    private String sharma;
    private String tajAc;
    private String sharmaAc;
    private String liftCoCustomer;
    private String liftCoAsset;
    private String gm;             // Hotel Taj login
    private String mrsSharma;      // Sharma household login

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE service_requests, tenant_counters, assets, customer_users, customers, "
                + "user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        liftCoAdmin = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);

        taj = id(send("/api/v1/customers", manager, "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        sharma = id(send("/api/v1/customers", manager, "{\"type\":\"INDIVIDUAL\",\"name\":\"Sharma household\"}"));
        liftCoCustomer = id(send("/api/v1/customers", liftCoAdmin, "{\"type\":\"BUSINESS\",\"name\":\"Tower One\"}"));
        tajAc = asset(manager, taj, "Lobby AC 1");
        sharmaAc = asset(manager, sharma, "Bedroom AC");
        liftCoAsset = asset(liftCoAdmin, liftCoCustomer, "Lift A");
        gm = customerLogin("coolair", manager, taj, "gm@hoteltaj.in");
        mrsSharma = customerLogin("coolair", manager, sharma, "sharma@home.in");
    }

    // ---------------- customer portal ----------------

    @Test
    void customerRaisesRequestsWithPerOrganizationNumbers() throws Exception {
        mockMvc.perform(raise(gm, tajAc, "AC leaking", "HIGH"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value("SR-000001"))
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.asset.name").value("Lobby AC 1"))
                .andExpect(jsonPath("$.raisedBy").doesNotExist());
        mockMvc.perform(raise(gm, null, "General checkup", "LOW"))
                .andExpect(jsonPath("$.reference").value("SR-000002"))
                .andExpect(jsonPath("$.asset").isEmpty());

        // LiftCo has its own numbering
        mockMvc.perform(post("/api/v1/service-requests").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(logJson(liftCoCustomer, liftCoAsset)))
                .andExpect(jsonPath("$.reference").value("SR-000001"));
    }

    @Test
    void customerCanOnlyUseTheirOwnActiveAssets() throws Exception {
        mockMvc.perform(raise(gm, sharmaAc, "Not mine", "LOW")).andExpect(status().isNotFound());
        mockMvc.perform(raise(gm, liftCoAsset, "Other org", "LOW")).andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/assets/" + tajAc + "/retire").header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}")).andExpect(status().isOk());
        mockMvc.perform(raise(gm, tajAc, "Retired", "LOW")).andExpect(status().isUnprocessableContent());

        assertThat(jdbc.queryForObject("SELECT count(*) FROM service_requests", Integer.class)).isZero();
        // failed attempts don't burn numbers: the counter rolled back with them
        mockMvc.perform(raise(gm, null, "First real one", "LOW")).andExpect(jsonPath("$.reference").value("SR-000001"));
    }

    @Test
    void customersSeeOnlyTheirOwnRequests() throws Exception {
        String tajRequest = id(mockMvc.perform(raise(gm, tajAc, "AC leaking", "HIGH")));
        mockMvc.perform(raise(mrsSharma, sharmaAc, "Noisy AC", "MEDIUM"));

        mockMvc.perform(get("/api/v1/portal/service-requests").header("Authorization", mrsSharma))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Noisy AC"));
        mockMvc.perform(get("/api/v1/portal/service-requests/" + tajRequest).header("Authorization", mrsSharma))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/portal/service-requests/" + tajRequest + "/cancel").header("Authorization", mrsSharma)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT status FROM service_requests WHERE id = ?::uuid", String.class, tajRequest))
                .isEqualTo("SUBMITTED");
    }

    @Test
    void customerCancelsOnlyWhileSubmitted() throws Exception {
        String first = id(mockMvc.perform(raise(gm, tajAc, "AC leaking", "HIGH")));
        mockMvc.perform(post("/api/v1/portal/service-requests/" + first + "/cancel").header("Authorization", gm)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        String second = id(mockMvc.perform(raise(gm, tajAc, "Again", "HIGH")));
        approve(second, 0, null).andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/portal/service-requests/" + second + "/cancel").header("Authorization", gm)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":1}"))
                .andExpect(status().isUnprocessableContent());
    }

    // ---------------- staff review ----------------

    @Test
    void managerReviewsTheQueue() throws Exception {
        String leak = id(mockMvc.perform(raise(gm, tajAc, "AC leaking", "URGENT")));
        String noisy = id(mockMvc.perform(raise(mrsSharma, sharmaAc, "Noisy AC", "MEDIUM")));

        mockMvc.perform(get("/api/v1/service-requests").param("status", "SUBMITTED").header("Authorization", manager))
                .andExpect(jsonPath("$.page.totalElements").value(2))
                .andExpect(jsonPath("$.content[0].title").value("Noisy AC")) // newest first
                .andExpect(jsonPath("$.content[0].customer.name").value("Sharma household"));
        mockMvc.perform(get("/api/v1/service-requests").param("q", "sr-000001").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(leak));
        mockMvc.perform(get("/api/v1/service-requests").param("q", "noisy").header("Authorization", manager))
                .andExpect(jsonPath("$.content[0].id").value(noisy));

        // approve, lowering the customer's "URGENT"
        approve(leak, 0, "HIGH")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.reviewedBy").isNotEmpty());
        approve(leak, 1, null).andExpect(status().isUnprocessableContent());

        // reject needs a reason, which the customer then sees
        mockMvc.perform(post("/api/v1/service-requests/" + noisy + "/reject").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(post("/api/v1/service-requests/" + noisy + "/reject").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"version\":0,\"reason\":\"Unit is under manufacturer warranty, call Daikin\"}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/portal/service-requests/" + noisy).header("Authorization", mrsSharma))
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.rejectionReason").value("Unit is under manufacturer warranty, call Daikin"));
    }

    @Test
    void staleVersionIsAConflict() throws Exception {
        String leak = id(mockMvc.perform(raise(gm, tajAc, "AC leaking", "HIGH")));
        approve(leak, 5, null).andExpect(status().isConflict());
    }

    @Test
    void staffLogPhoneInRequests() throws Exception {
        mockMvc.perform(post("/api/v1/service-requests").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content(logJson(taj, tajAc)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.customer.name").value("Hotel Taj"))
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
        // asset of a different customer
        mockMvc.perform(post("/api/v1/service-requests").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content(logJson(taj, sharmaAc)))
                .andExpect(status().isNotFound());
        // customer of another organization
        mockMvc.perform(post("/api/v1/service-requests").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content(logJson(liftCoCustomer, null)))
                .andExpect(status().isNotFound());
    }

    @Test
    void rolesAreEnforced() throws Exception {
        String technician = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        mockMvc.perform(get("/api/v1/service-requests").header("Authorization", technician)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/service-requests").header("Authorization", gm)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/portal/service-requests").header("Authorization", manager)).andExpect(status().isForbidden());
    }

    // ---------------- cross-tenant ----------------

    @Test
    void anotherOrganizationCannotSeeOrDecideRequests() throws Exception {
        String leak = id(mockMvc.perform(raise(gm, tajAc, "AC leaking", "HIGH")));

        mockMvc.perform(get("/api/v1/service-requests").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/v1/service-requests/" + leak).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/service-requests/" + leak + "/approve").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0}"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/service-requests/" + leak + "/reject").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"reason\":\"x\"}"))
                .andExpect(status().isNotFound());
        assertThat(jdbc.queryForObject("SELECT status FROM service_requests WHERE id = ?::uuid", String.class, leak))
                .isEqualTo("SUBMITTED");
    }

    @Test
    void databaseEnforcesSameOrganizationAndRejectionReason() throws Exception {
        String leak = id(mockMvc.perform(raise(gm, tajAc, "AC leaking", "HIGH")));

        assertThatThrownBy(() -> jdbc.update("UPDATE service_requests SET asset_id = ?::uuid WHERE id = ?::uuid",
                liftCoAsset, leak))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_service_requests_asset");
        assertThatThrownBy(() -> jdbc.update("""
                        UPDATE service_requests SET status = 'REJECTED', reviewed_by = raised_by, reviewed_at = now()
                        WHERE id = ?::uuid""", leak))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ck_service_requests_rejection_reason");
    }

    /** Regression (found in Milestone 9): a page where no request has an asset used to fail with a 500. */
    @Test
    void listsWorkWhenNoRequestHasAnAsset() throws Exception {
        mockMvc.perform(raise(gm, null, "General checkup", "LOW")).andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/service-requests").header("Authorization", manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].asset").isEmpty());
        mockMvc.perform(get("/api/v1/portal/service-requests").header("Authorization", gm))
                .andExpect(status().isOk());
    }

    // ---------------- numbering under concurrency ----------------

    @Test
    void parallelRequestsGetDistinctGapFreeNumbers() throws Exception {
        int count = 8;
        ExecutorService pool = Executors.newFixedThreadPool(count);
        try {
            List<Callable<String>> tasks = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                int n = i;
                tasks.add(() -> JsonPath.read(mockMvc.perform(raise(gm, null, "Parallel " + n, "LOW"))
                        .andExpect(status().isCreated())
                        .andReturn().getResponse().getContentAsString(), "$.reference"));
            }
            List<String> references = new ArrayList<>();
            for (Future<String> future : pool.invokeAll(tasks)) {
                references.add(future.get());
            }
            assertThat(references).doesNotHaveDuplicates().hasSize(count);
            assertThat(references).containsExactlyInAnyOrder("SR-000001", "SR-000002", "SR-000003", "SR-000004",
                    "SR-000005", "SR-000006", "SR-000007", "SR-000008");
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------------- helpers ----------------

    private void staff(Tenant tenant, String email, UserRole role) {
        userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role));
    }

    private org.springframework.test.web.servlet.ResultActions send(String path, String token, String json)
            throws Exception {
        return mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(path)
                .header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(org.springframework.test.web.servlet.ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String asset(String token, String customerId, String name) throws Exception {
        return id(send("/api/v1/assets", token,
                "{\"customerId\":\"%s\",\"name\":\"%s\",\"category\":\"HVAC\"}".formatted(customerId, name)));
    }

    private String customerLogin(String orgCode, String token, String customerId, String email) throws Exception {
        String body = send("/api/v1/customers/" + customerId + "/logins", token,
                "{\"fullName\":\"Login\",\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        String raw = url.substring(url.indexOf("#token=") + "#token=".length());
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/invitations/accept")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(raw, PASSWORD)))
                .andExpect(status().isNoContent());
        return LoginHelper.bearerForTenantUser(mockMvc, orgCode, email, PASSWORD);
    }

    private static org.springframework.test.web.servlet.RequestBuilder raise(String token, String assetId, String title,
                                                                            String priority) {
        String asset = assetId == null ? "null" : "\"" + assetId + "\"";
        return org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/api/v1/portal/service-requests")
                .header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"assetId":%s,"title":"%s","description":"Water dripping since morning","priority":"%s",
                         "preferredDate":"2026-12-01"}""".formatted(asset, title, priority));
    }

    private org.springframework.test.web.servlet.ResultActions approve(String id, long version, String priority)
            throws Exception {
        String p = priority == null ? "null" : "\"" + priority + "\"";
        return send("/api/v1/service-requests/" + id + "/approve", manager,
                "{\"version\":%d,\"priority\":%s}".formatted(version, p));
    }

    private static String logJson(String customerId, String assetId) {
        String asset = assetId == null ? "null" : "\"" + assetId + "\"";
        return """
                {"customerId":"%s","assetId":%s,"title":"Phone call: AC not cooling","description":"Called at 10am",
                 "priority":"MEDIUM"}""".formatted(customerId, asset);
    }
}
