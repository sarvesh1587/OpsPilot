package com.opspilot.workorder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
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
 * Scheduling: visit windows and "a technician can't be in two places at once".
 * Times are UTC ("Z"); 10:00Z-12:00Z on 1 December 2026 unless stated otherwise.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class SchedulingIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String DAY = "2026-12-01T";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String liftCoAdmin;
    private UUID tara;
    private UUID tom;
    private UUID lalit;
    private String taraToken;
    private String taj;
    private String liftCoCustomer;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE work_order_assignments, work_orders, service_requests, tenant_counters, assets, "
                + "customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        tom = staff(coolAir, "tom@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        lalit = staff(liftCo, "lalit@liftco.in", UserRole.TECHNICIAN);
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        liftCoAdmin = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);
        taraToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);

        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        liftCoCustomer = id(send(liftCoAdmin, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Tower One\"}"));
    }

    @Test
    void scheduledJobShowsForStaffTechnicianAndCalendar() throws Exception {
        String wo = job(manager, taj, tara);

        schedule(wo, "10:00:00+05:30", "12:00:00+05:30", 0) // the UI may send local time with an offset
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduledStart").value("2026-12-01T04:30:00Z"))
                .andExpect(jsonPath("$.scheduledEnd").value("2026-12-01T06:30:00Z"));

        mockMvc.perform(get("/api/v1/technician/work-orders/" + wo).header("Authorization", taraToken))
                .andExpect(jsonPath("$.scheduledStart").value("2026-12-01T04:30:00Z"));
        mockMvc.perform(get("/api/v1/schedule").param("from", DAY + "00:00:00Z").param("to", "2026-12-02T00:00:00Z")
                        .header("Authorization", manager))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reference").value("WO-000001"))
                .andExpect(jsonPath("$[0].customer.name").value("Hotel Taj"))
                .andExpect(jsonPath("$[0].technicians[0].name").value("tara"));
        mockMvc.perform(get("/api/v1/technician/schedule").param("from", DAY + "00:00:00Z")
                        .param("to", "2026-12-02T00:00:00Z").header("Authorization", taraToken))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void technicianCannotBeDoubleBooked() throws Exception {
        String first = job(manager, taj, tara);
        schedule(first, "10:00:00Z", "12:00:00Z", 0).andExpect(status().isOk());

        // overlapping job for Tara: scheduling it is refused with a clear message
        String second = job(manager, taj, tara);
        schedule(second, "11:00:00Z", "13:00:00Z", 0)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("tara is already booked on WO-000001 at that time"));
        // back-to-back is fine: [10:00, 12:00) and [12:00, 14:00) don't overlap
        schedule(second, "12:00:00Z", "14:00:00Z", 0).andExpect(status().isOk());

        // adding Tara to a scheduled job that clashes is refused too
        String third = job(manager, taj, tom);
        schedule(third, "13:00:00Z", "15:00:00Z", 0).andExpect(status().isOk());
        send(manager, "/api/v1/work-orders/" + third + "/assignments", "{\"technicianIds\":[\"%s\"]}".formatted(tara))
                .andExpect(status().isConflict());
    }

    @Test
    void decliningOrCancellingFreesTheTechniciansTime() throws Exception {
        String first = job(manager, taj, tara);
        schedule(first, "10:00:00Z", "12:00:00Z", 0);
        String second = job(manager, taj, tara);
        schedule(second, "10:00:00Z", "12:00:00Z", 0).andExpect(status().isConflict());

        mockMvc.perform(post("/api/v1/technician/work-orders/" + first + "/decline").header("Authorization", taraToken)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\"Clash\"}"))
                .andExpect(status().isOk());
        schedule(second, "10:00:00Z", "12:00:00Z", 0).andExpect(status().isOk());

        String third = job(manager, taj, tom);
        schedule(third, "16:00:00Z", "17:00:00Z", 0);
        send(manager, "/api/v1/work-orders/" + third + "/cancel", "{\"version\":1,\"reason\":\"Customer away\"}")
                .andExpect(status().isOk());
        String fourth = job(manager, taj, tom);
        schedule(fourth, "16:00:00Z", "17:00:00Z", 0).andExpect(status().isOk());
    }

    @Test
    void availableTechniciansExcludesBusyOnes() throws Exception {
        String wo = job(manager, taj, tara);
        schedule(wo, "10:00:00Z", "12:00:00Z", 0);

        mockMvc.perform(get("/api/v1/schedule/available-technicians").param("start", DAY + "11:00:00Z")
                        .param("end", DAY + "11:30:00Z").header("Authorization", manager))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].name").value("tom"));
        mockMvc.perform(get("/api/v1/schedule/available-technicians").param("start", DAY + "12:00:00Z")
                        .param("end", DAY + "13:00:00Z").header("Authorization", manager))
                .andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void windowsAreValidated() throws Exception {
        String wo = job(manager, taj, tara);
        schedule(wo, "12:00:00Z", "10:00:00Z", 0).andExpect(status().isBadRequest());
        mockMvc.perform(put("/api/v1/work-orders/" + wo + "/schedule").header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"start\":\"2026-12-01T10:00:00Z\",\"end\":\"2026-12-20T10:00:00Z\",\"version\":0}"))
                .andExpect(status().isBadRequest());
        schedule(wo, "10:00:00Z", "12:00:00Z", 7).andExpect(status().isConflict()); // stale version
        mockMvc.perform(get("/api/v1/schedule").param("from", "2026-12-01T00:00:00Z").param("to", "2027-02-01T00:00:00Z")
                        .header("Authorization", manager))
                .andExpect(status().isBadRequest());

        send(manager, "/api/v1/work-orders/" + wo + "/cancel", "{\"version\":0,\"reason\":\"x\"}");
        schedule(wo, "10:00:00Z", "12:00:00Z", 1).andExpect(status().isUnprocessableContent());
    }

    @Test
    void unscheduleRemovesTheJobFromTheCalendar() throws Exception {
        String wo = job(manager, taj, tara);
        schedule(wo, "10:00:00Z", "12:00:00Z", 0);
        send(manager, "/api/v1/work-orders/" + wo + "/unschedule", "{\"version\":1}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scheduledStart").isEmpty());
        mockMvc.perform(get("/api/v1/schedule").param("from", DAY + "00:00:00Z").param("to", "2026-12-02T00:00:00Z")
                        .header("Authorization", manager))
                .andExpect(jsonPath("$.length()").value(0));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_order_assignments WHERE busy_start IS NOT NULL",
                Integer.class)).isZero();
    }

    @Test
    void organizationsDontSeeOrBlockEachOther() throws Exception {
        String coolAirJob = job(manager, taj, tara);
        schedule(coolAirJob, "10:00:00Z", "12:00:00Z", 0);
        String liftCoJob = job(liftCoAdmin, liftCoCustomer, lalit);

        // LiftCo can schedule its own technician at the same time, but can't touch or see CoolAir's job
        mockMvc.perform(put("/api/v1/work-orders/" + liftCoJob + "/schedule").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(window("10:00:00Z", "12:00:00Z", 0)))
                .andExpect(status().isOk());
        mockMvc.perform(put("/api/v1/work-orders/" + coolAirJob + "/schedule").header("Authorization", liftCoAdmin)
                        .contentType(MediaType.APPLICATION_JSON).content(window("14:00:00Z", "15:00:00Z", 1)))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/schedule").param("from", DAY + "00:00:00Z").param("to", "2026-12-02T00:00:00Z")
                        .header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").doesNotExist())
                .andExpect(jsonPath("$[0].workOrderId").value(liftCoJob));
        mockMvc.perform(get("/api/v1/schedule/available-technicians").param("start", DAY + "10:00:00Z")
                        .param("end", DAY + "11:00:00Z").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.length()").value(0)); // only Lalit, and he's busy
    }

    @Test
    void databaseRefusesOverlappingRowsForOneTechnician() throws Exception {
        String first = job(manager, taj, tara);
        schedule(first, "10:00:00Z", "12:00:00Z", 0);
        String second = job(manager, taj, tara);

        assertThatThrownBy(() -> jdbc.update("""
                        UPDATE work_order_assignments SET busy_start = ?, busy_end = ?
                        WHERE work_order_id = ?::uuid""",
                Timestamp.from(Instant.parse(DAY + "11:00:00Z")), Timestamp.from(Instant.parse(DAY + "13:00:00Z")), second))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("ex_wo_assignments_no_double_booking");
    }

    /**
     * Two managers book Tara on two different jobs for overlapping times at the same moment. Both pass the friendly
     * pre-check (neither sees the other's uncommitted row); the exclusion constraint lets only one commit.
     */
    @Test
    void twoManagersBookingTheSameTechnicianAtOnce() throws Exception {
        String first = job(manager, taj, tara);
        String second = job(manager, taj, tara);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> both = List.of(
                    () -> schedule(first, "10:00:00Z", "12:00:00Z", 0).andReturn().getResponse().getStatus(),
                    () -> schedule(second, "11:00:00Z", "13:00:00Z", 0).andReturn().getResponse().getStatus());
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(both)) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(200, 409);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_order_assignments WHERE busy_start IS NOT NULL",
                Integer.class)).isEqualTo(1);
    }

    // ---------------- helpers ----------------

    private UUID staff(Tenant tenant, String email, UserRole role) {
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role)).getId();
    }

    private ResultActions send(String token, String path, String json) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String job(String token, String customerId, UUID technician) throws Exception {
        return id(send(token, "/api/v1/work-orders", """
                {"customerId":"%s","title":"Service visit","description":"Check unit","priority":"MEDIUM",
                 "technicianIds":["%s"]}""".formatted(customerId, technician)).andExpect(status().isCreated()));
    }

    private ResultActions schedule(String wo, String start, String end, long version) throws Exception {
        return mockMvc.perform(put("/api/v1/work-orders/" + wo + "/schedule").header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content(window(start, end, version)));
    }

    private static String window(String start, String end, long version) {
        return "{\"start\":\"%s%s\",\"end\":\"%s%s\",\"version\":%d}".formatted(DAY, start, DAY, end, version);
    }
}
