package com.opspilot.location;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.UUID;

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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** Site pins, live technician location, day map and day route (D-081). CoolAir: Ravi, Tara, Arjun. LiftCo: Anu. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class LocationIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String DAY = "2026-12-01"; // 10:00Z = 15:30 in Kolkata, same day

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String tara;
    private String arjun;
    private String liftCo;
    private String taj;
    private UUID taraId;
    private UUID arjunId;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE notifications, email_outbox, work_order_assignments, work_orders, service_requests, "
                + "tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant lift = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        taraId = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        arjunId = staff(coolAir, "arjun@coolair.in", UserRole.TECHNICIAN);
        staff(lift, "anu@liftco.in", UserRole.ADMIN);
        manager = login("coolair", "ravi@coolair.in");
        tara = login("coolair", "tara@coolair.in");
        arjun = login("coolair", "arjun@coolair.in");
        liftCo = login("liftco", "anu@liftco.in");
        taj = id(call(post("/api/v1/customers"), manager,
                "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\",\"addressLine1\":\"Apollo Bunder\",\"city\":\"Mumbai\"}"));
    }

    @Test
    void theOfficePinsASiteAndOnlyItsOwnOrganizationCan() throws Exception {
        call(put("/api/v1/customers/" + taj + "/location"), manager, "{\"latitude\":18.921984,\"longitude\":72.833015,\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.latitude").value(18.921984))
                .andExpect(jsonPath("$.longitude").value(72.833015))
                .andExpect(jsonPath("$.version").value(1));
        call(put("/api/v1/customers/" + taj + "/location"), manager, "{\"latitude\":18.9,\"longitude\":null,\"version\":1}")
                .andExpect(status().isBadRequest()); // both or neither
        call(put("/api/v1/customers/" + taj + "/location"), manager, "{\"latitude\":95,\"longitude\":72.8,\"version\":1}")
                .andExpect(status().isBadRequest());
        call(put("/api/v1/customers/" + taj + "/location"), manager, "{\"latitude\":18.9,\"longitude\":72.8,\"version\":0}")
                .andExpect(status().isConflict()); // stale version
        call(put("/api/v1/customers/" + taj + "/location"), liftCo, "{\"latitude\":1,\"longitude\":1,\"version\":1}")
                .andExpect(status().isNotFound());
        call(put("/api/v1/customers/" + taj + "/location"), tara, "{\"latitude\":1,\"longitude\":1,\"version\":1}")
                .andExpect(status().isForbidden());
        call(put("/api/v1/customers/" + taj + "/location"), manager, "{\"latitude\":null,\"longitude\":null,\"version\":1}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.latitude").doesNotExist());
    }

    @Test
    void theDayMapShowsScheduledJobsWithSitesAndEachTechnicianSeesOnlyTheirOwnRoute() throws Exception {
        call(put("/api/v1/customers/" + taj + "/location"), manager, "{\"latitude\":18.921984,\"longitude\":72.833015,\"version\":0}");
        String afternoon = scheduledJob("AC service", taraId, "2026-12-01T10:00:00Z", "2026-12-01T11:00:00Z");
        String morning = scheduledJob("Chiller check", taraId, "2026-12-01T04:00:00Z", "2026-12-01T05:00:00Z");
        String arjuns = scheduledJob("Lift lobby AC", arjunId, "2026-12-01T06:00:00Z", "2026-12-01T07:00:00Z");
        scheduledJob("Next day job", taraId, "2026-12-02T06:00:00Z", "2026-12-02T07:00:00Z");

        mockMvc.perform(get("/api/v1/map").param("date", DAY).header("Authorization", manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeZone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.jobs.length()").value(3))
                .andExpect(jsonPath("$.jobs[0].workOrderId").value(morning))
                .andExpect(jsonPath("$.jobs[1].workOrderId").value(arjuns))
                .andExpect(jsonPath("$.jobs[2].workOrderId").value(afternoon))
                .andExpect(jsonPath("$.jobs[0].customer.latitude").value(18.921984))
                .andExpect(jsonPath("$.jobs[0].customer.address").value("Apollo Bunder, Mumbai"))
                .andExpect(jsonPath("$.jobs[1].technicians[0].id").value(arjunId.toString()));

        mockMvc.perform(get("/api/v1/technician/route").param("date", DAY).header("Authorization", tara))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stops.length()").value(2))
                .andExpect(jsonPath("$.stops[0].title").value("Chiller check"))
                .andExpect(jsonPath("$.stops[1].title").value("AC service"));
        mockMvc.perform(get("/api/v1/technician/route").param("date", DAY).header("Authorization", arjun))
                .andExpect(jsonPath("$.stops.length()").value(1))
                .andExpect(jsonPath("$.stops[0].title").value("Lift lobby AC"));

        // another organization sees none of it; a technician can't open the office map
        mockMvc.perform(get("/api/v1/map").param("date", DAY).header("Authorization", liftCo))
                .andExpect(status().isOk()).andExpect(jsonPath("$.jobs.length()").value(0));
        mockMvc.perform(get("/api/v1/map").header("Authorization", tara)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/technician/route").header("Authorization", manager)).andExpect(status().isForbidden());

        // a declined visit leaves the technician's route
        call(post("/api/v1/technician/work-orders/" + afternoon + "/decline"), tara, "{\"reason\":\"On leave\"}").andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/technician/route").param("date", DAY).header("Authorization", tara))
                .andExpect(jsonPath("$.stops.length()").value(1));
    }

    @Test
    void aTechnicianSharesTheLatestPositionOnlyWithTheirOfficeAndCanStop() throws Exception {
        mockMvc.perform(get("/api/v1/technician/location").header("Authorization", tara))
                .andExpect(jsonPath("$.sharing").value(false));
        call(put("/api/v1/technician/location"), tara, "{\"latitude\":19.076,\"longitude\":72.8777,\"accuracyMeters\":25}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.sharing").value(true));
        call(put("/api/v1/technician/location"), tara, "{\"latitude\":19.08,\"longitude\":72.88,\"accuracyMeters\":10}")
                .andExpect(status().isOk());
        org.assertj.core.api.Assertions.assertThat(jdbc.queryForObject("SELECT count(*) FROM technician_locations", Integer.class))
                .isEqualTo(1); // latest only, no trail

        mockMvc.perform(get("/api/v1/map").header("Authorization", manager))
                .andExpect(jsonPath("$.technicians.length()").value(1))
                .andExpect(jsonPath("$.technicians[0].id").value(taraId.toString()))
                .andExpect(jsonPath("$.technicians[0].latitude").value(19.08))
                .andExpect(jsonPath("$.technicians[0].accuracyMeters").value(10));
        mockMvc.perform(get("/api/v1/map").header("Authorization", liftCo))
                .andExpect(jsonPath("$.technicians.length()").value(0));

        // an old position (phone went off-line) is not shown as if Tara were standing there
        jdbc.update("UPDATE technician_locations SET recorded_at = now() - interval '13 hours'");
        mockMvc.perform(get("/api/v1/map").header("Authorization", manager)).andExpect(jsonPath("$.technicians.length()").value(0));

        call(put("/api/v1/technician/location"), tara, "{\"latitude\":19.08,\"longitude\":72.88}").andExpect(status().isOk());
        mockMvc.perform(delete("/api/v1/technician/location").header("Authorization", tara)).andExpect(status().isNoContent());
        mockMvc.perform(get("/api/v1/map").header("Authorization", manager)).andExpect(jsonPath("$.technicians.length()").value(0));
        mockMvc.perform(get("/api/v1/technician/location").header("Authorization", tara)).andExpect(jsonPath("$.sharing").value(false));

        // bad positions, and only technicians share
        call(put("/api/v1/technician/location"), tara, "{\"latitude\":-91,\"longitude\":72.88}").andExpect(status().isBadRequest());
        call(put("/api/v1/technician/location"), tara, "{\"longitude\":72.88}").andExpect(status().isBadRequest());
        call(put("/api/v1/technician/location"), manager, "{\"latitude\":19,\"longitude\":72}").andExpect(status().isForbidden());
        call(put("/api/v1/technician/location"), liftCo, "{\"latitude\":19,\"longitude\":72}").andExpect(status().isForbidden());
    }

    private String scheduledJob(String title, UUID technician, String start, String end) throws Exception {
        String wo = id(call(post("/api/v1/work-orders"), manager, """
                {"customerId":"%s","title":"%s","description":"Check unit","priority":"MEDIUM","technicianIds":["%s"]}"""
                .formatted(taj, title, technician)).andExpect(status().isCreated()));
        call(put("/api/v1/work-orders/" + wo + "/schedule"), manager,
                "{\"start\":\"%s\",\"end\":\"%s\",\"version\":0}".formatted(start, end)).andExpect(status().isOk());
        return wo;
    }

    private UUID staff(Tenant tenant, String email, UserRole role) {
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role)).getId();
    }

    private String login(String org, String email) throws Exception {
        return LoginHelper.bearerForTenantUser(mockMvc, org, email, PASSWORD);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, String token, String json) throws Exception {
        return mockMvc.perform(request.header("Authorization", token).contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }
}
