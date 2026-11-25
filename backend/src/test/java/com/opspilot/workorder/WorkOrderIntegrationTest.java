package com.opspilot.workorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
import org.springframework.test.web.servlet.ResultActions;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/**
 * Work orders. CoolAir: manager Ravi, technicians Tara, Tom and Tina, customers Hotel Taj (GM login) and Sharma.
 * LiftCo: admin Anu and technician Lalit.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class WorkOrderIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private Tenant coolAir;
    private String manager;
    private String liftCoAdmin;
    private UUID ravi;
    private UUID tara;
    private UUID tom;
    private UUID tina;
    private UUID lalit;
    private String taraToken;
    private String tomToken;
    private String tinaToken;
    private String taj;
    private String sharma;
    private String tajAc;
    private String sharmaAc;
    private String gm;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE work_order_assignments, work_orders, service_requests, tenant_counters, assets, "
                + "customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        ravi = staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        tom = staff(coolAir, "tom@coolair.in", UserRole.TECHNICIAN);
        tina = staff(coolAir, "tina@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        lalit = staff(liftCo, "lalit@liftco.in", UserRole.TECHNICIAN);

        manager = login("coolair", "ravi@coolair.in");
        liftCoAdmin = login("liftco", "anu@liftco.in");
        taraToken = login("coolair", "tara@coolair.in");
        tomToken = login("coolair", "tom@coolair.in");
        tinaToken = login("coolair", "tina@coolair.in");

        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\",\"phone\":\"+91-98\",\"city\":\"Pune\"}"));
        sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"Sharma household\"}"));
        tajAc = id(send(manager, "/api/v1/assets",
                "{\"customerId\":\"%s\",\"name\":\"Lobby AC 1\",\"category\":\"HVAC\",\"location\":\"Lobby\"}".formatted(taj)));
        sharmaAc = id(send(manager, "/api/v1/assets",
                "{\"customerId\":\"%s\",\"name\":\"Bedroom AC\",\"category\":\"HVAC\"}".formatted(sharma)));
        gm = customerLogin(taj, "gm@hoteltaj.in");
    }

    // ---------------- creating ----------------

    @Test
    void approvedRequestBecomesOneWorkOrderWithTechnicians() throws Exception {
        String request = approvedRequest();

        convert(request, tara, tom)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value("WO-000001"))
                .andExpect(jsonPath("$.serviceRequest.name").value("SR-000001"))
                .andExpect(jsonPath("$.customer.name").value("Hotel Taj"))
                .andExpect(jsonPath("$.asset.name").value("Lobby AC 1"))
                .andExpect(jsonPath("$.title").value("AC leaking"))
                .andExpect(jsonPath("$.priority").value("HIGH"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.assignments.length()").value(2))
                .andExpect(jsonPath("$.assignments[0].status").value("PENDING"))
                .andExpect(jsonPath("$.assignments[0].technician.name").value("tara"));

        convert(request).andExpect(status().isConflict());
    }

    @Test
    void onlyApprovedRequestsOfOwnOrganizationCanBeConverted() throws Exception {
        String submitted = id(raise());
        convert(submitted).andExpect(status().isUnprocessableContent());
        mockMvc.perform(post("/api/v1/work-orders/from-service-request").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceRequestId\":\"%s\"}".formatted(approvedRequest())))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyActiveTechniciansOfOwnOrganizationCanBeAssigned() throws Exception {
        planned(taj, tajAc, lalit).andExpect(status().isNotFound());                 // other organization
        planned(taj, tajAc, ravi).andExpect(status().isUnprocessableContent());      // a manager, not a technician
        UUID gmUserId = UUID.fromString(JsonPath.read(mockMvc.perform(get("/api/v1/auth/me").header("Authorization", gm))
                .andReturn().getResponse().getContentAsString(), "$.id"));
        planned(taj, tajAc, gmUserId).andExpect(status().isNotFound());              // customer login
        planned(taj, sharmaAc).andExpect(status().isNotFound());                     // asset of another customer
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_orders", Integer.class)).isZero();

        planned(taj, tajAc, tara)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value("WO-000001")); // failed attempts didn't use numbers
    }

    // ---------------- technician flow ----------------

    @Test
    void techniciansAcceptDeclineStartAndComplete() throws Exception {
        String wo = id(convert(approvedRequest(), tara, tom));

        mockMvc.perform(get("/api/v1/technician/work-orders").header("Authorization", taraToken))
                .andExpect(jsonPath("$.page.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].customerName").value("Hotel Taj"))
                .andExpect(jsonPath("$.content[0].myAssignment").value("PENDING"));
        mockMvc.perform(get("/api/v1/technician/work-orders/" + wo).header("Authorization", tinaToken))
                .andExpect(status().isNotFound()); // not on this job

        tech(taraToken, wo, "start", null).andExpect(status().isUnprocessableContent()); // must accept first
        tech(taraToken, wo, "accept", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.myAssignment").value("ACCEPTED"))
                .andExpect(jsonPath("$.customer.phone").value("+91-98"))
                .andExpect(jsonPath("$.asset.location").value("Lobby"));
        tech(tomToken, wo, "decline", "{\"reason\":\"On leave tomorrow\"}").andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/technician/work-orders/" + wo).header("Authorization", tomToken))
                .andExpect(status().isNotFound()); // declined: off the job

        tech(taraToken, wo, "complete", "{\"notes\":\"x\"}").andExpect(status().isUnprocessableContent()); // not started
        tech(taraToken, wo, "start", null).andExpect(jsonPath("$.status").value("IN_PROGRESS"));
        tech(taraToken, wo, "decline", "{\"reason\":\"too late\"}").andExpect(status().isUnprocessableContent());
        tech(taraToken, wo, "complete", "{\"notes\":\"Replaced drain pipe, tested 30 min\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));

        mockMvc.perform(get("/api/v1/work-orders/" + wo).header("Authorization", manager))
                .andExpect(jsonPath("$.assignments[?(@.technician.name == 'tom')].declineReason").value("On leave tomorrow"))
                .andExpect(jsonPath("$.completedAt").isNotEmpty());

        // the customer follows progress in the portal
        mockMvc.perform(get("/api/v1/portal/work-orders").header("Authorization", gm))
                .andExpect(jsonPath("$.content[0].reference").value("WO-000001"))
                .andExpect(jsonPath("$.content[0].serviceRequestReference").value("SR-000001"))
                .andExpect(jsonPath("$.content[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.content[0].technicians[0]").value("tara"))
                .andExpect(jsonPath("$.content[0].completionNotes").value("Replaced drain pipe, tested 30 min"));
    }

    @Test
    void managerAddsAndRemovesTechnicians() throws Exception {
        String wo = id(planned(taj, tajAc, tara));

        send(manager, "/api/v1/work-orders/" + wo + "/assignments", "{\"technicianIds\":[\"%s\"]}".formatted(tara))
                .andExpect(status().isUnprocessableContent()); // already on it
        send(manager, "/api/v1/work-orders/" + wo + "/assignments", "{\"technicianIds\":[\"%s\"]}".formatted(tina))
                .andExpect(jsonPath("$.assignments.length()").value(2));
        mockMvc.perform(delete("/api/v1/work-orders/" + wo + "/assignments/" + tina).header("Authorization", manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignments[?(@.technician.name == 'tina')].status").value("REMOVED"));
        tech(tinaToken, wo, "accept", null).andExpect(status().isNotFound());

        // the only accepted technician can't be removed once the job is running
        tech(taraToken, wo, "accept", null);
        tech(taraToken, wo, "start", null);
        mockMvc.perform(delete("/api/v1/work-orders/" + wo + "/assignments/" + tara).header("Authorization", manager))
                .andExpect(status().isUnprocessableContent());

        // a removed technician can be brought back
        send(manager, "/api/v1/work-orders/" + wo + "/assignments", "{\"technicianIds\":[\"%s\"]}".formatted(tina))
                .andExpect(jsonPath("$.assignments[?(@.technician.name == 'tina')].status").value("PENDING"));
    }

    @Test
    void cancelledWorkOrderIsFrozen() throws Exception {
        String wo = id(planned(taj, tajAc, tara));
        send(manager, "/api/v1/work-orders/" + wo + "/cancel", "{\"version\":0,\"reason\":\"Customer sold the building\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        tech(taraToken, wo, "accept", null).andExpect(status().isUnprocessableContent());
        send(manager, "/api/v1/work-orders/" + wo + "/assignments", "{\"technicianIds\":[\"%s\"]}".formatted(tom))
                .andExpect(status().isUnprocessableContent());
        send(manager, "/api/v1/work-orders/" + wo + "/cancel", "{\"version\":1,\"reason\":\"again\"}")
                .andExpect(status().isUnprocessableContent());
    }

    @Test
    void rolesAreSeparated() throws Exception {
        mockMvc.perform(get("/api/v1/work-orders").header("Authorization", taraToken)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/technician/work-orders").header("Authorization", manager)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/technician/work-orders").header("Authorization", gm)).andExpect(status().isForbidden());
    }

    // ---------------- isolation ----------------

    @Test
    void anotherOrganizationCannotSeeOrTouchWorkOrders() throws Exception {
        String wo = id(planned(taj, tajAc, tara));
        String lalitToken = login("liftco", "lalit@liftco.in");

        mockMvc.perform(get("/api/v1/work-orders").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/v1/work-orders/" + wo).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/work-orders/" + wo + "/assignments").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"technicianIds\":[\"%s\"]}".formatted(lalit)))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/v1/work-orders/" + wo + "/cancel").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"version\":0,\"reason\":\"x\"}"))
                .andExpect(status().isNotFound());
        tech(lalitToken, wo, "accept", null).andExpect(status().isNotFound());

        assertThat(jdbc.queryForObject("SELECT status FROM work_orders WHERE id = ?::uuid", String.class, wo))
                .isEqualTo("OPEN");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_order_assignments", Integer.class)).isEqualTo(1);
    }

    @Test
    void customerSeesOnlyTheirOwnWorkOrders() throws Exception {
        String sharmaWo = id(planned(sharma, sharmaAc, tara));
        mockMvc.perform(get("/api/v1/portal/work-orders").header("Authorization", gm))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/v1/portal/work-orders/" + sharmaWo).header("Authorization", gm))
                .andExpect(status().isNotFound());
    }

    @Test
    void databaseRejectsAssigningAnotherOrganizationsUser() throws Exception {
        String wo = id(planned(taj, tajAc));
        assertThatThrownBy(() -> jdbc.update("""
                        INSERT INTO work_order_assignments (id, tenant_id, work_order_id, technician_id, status,
                                                            assigned_by, assigned_at)
                        VALUES (gen_random_uuid(), ?, ?::uuid, ?, 'PENDING', ?, ?)""",
                coolAir.getId(), wo, lalit, ravi, Timestamp.from(Instant.now())))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("fk_wo_assignments_technician");
    }

    // ---------------- concurrency ----------------

    /** Tara and Tom press "start" at the same moment: exactly one wins, the other gets a clear 422. */
    @Test
    void twoTechniciansStartingAtOnceOnlyOneSucceeds() throws Exception {
        String wo = id(planned(taj, tajAc, tara, tom));
        tech(taraToken, wo, "accept", null).andExpect(status().isOk());
        tech(tomToken, wo, "accept", null).andExpect(status().isOk());

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> both = List.of(
                    () -> tech(taraToken, wo, "start", null).andReturn().getResponse().getStatus(),
                    () -> tech(tomToken, wo, "start", null).andReturn().getResponse().getStatus());
            List<Integer> statuses = new java.util.ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(both)) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 422);
        } finally {
            pool.shutdownNow();
        }
    }

    // ---------------- helpers ----------------

    private UUID staff(Tenant tenant, String email, UserRole role) {
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role)).getId();
    }

    private String login(String org, String email) throws Exception {
        return LoginHelper.bearerForTenantUser(mockMvc, org, email, PASSWORD);
    }

    private ResultActions send(String token, String path, String json) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private ResultActions tech(String token, String wo, String action, String json) throws Exception {
        var request = post("/api/v1/technician/work-orders/" + wo + "/" + action).header("Authorization", token);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }

    private ResultActions raise() throws Exception {
        return send(gm, "/api/v1/portal/service-requests", """
                {"assetId":"%s","title":"AC leaking","description":"Water dripping","priority":"HIGH"}""".formatted(tajAc));
    }

    private String approvedRequest() throws Exception {
        String request = id(raise());
        send(manager, "/api/v1/service-requests/" + request + "/approve", "{\"version\":0}").andExpect(status().isOk());
        return request;
    }

    private ResultActions convert(String requestId, UUID... technicians) throws Exception {
        return send(manager, "/api/v1/work-orders/from-service-request",
                "{\"serviceRequestId\":\"%s\",\"technicianIds\":%s}".formatted(requestId, ids(technicians)));
    }

    private ResultActions planned(String customerId, String assetId, UUID... technicians) throws Exception {
        return send(manager, "/api/v1/work-orders", """
                {"customerId":"%s","assetId":"%s","title":"Quarterly service","description":"Clean filters",
                 "priority":"MEDIUM","technicianIds":%s}""".formatted(customerId, assetId, ids(technicians)));
    }

    private static String ids(UUID... ids) {
        return java.util.Arrays.stream(ids).map(i -> "\"" + i + "\"")
                .collect(java.util.stream.Collectors.joining(",", "[", "]"));
    }

    private String customerLogin(String customerId, String email) throws Exception {
        String body = send(manager, "/api/v1/customers/" + customerId + "/logins",
                "{\"fullName\":\"GM\",\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        String raw = url.substring(url.indexOf("#token=") + "#token=".length());
        mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(raw, PASSWORD)))
                .andExpect(status().isNoContent());
        return login("coolair", email);
    }
}
