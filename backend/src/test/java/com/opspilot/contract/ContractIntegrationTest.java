package com.opspilot.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;
import java.time.ZoneId;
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
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;

/** AMC contracts and their automatic visit jobs (D-079). CoolAir: manager Ravi, technician Tara, customers Hotel Taj and Sharma. LiftCo: admin Anu. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ContractIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ContractService contracts;

    private String passwordHash;
    private String manager;
    private String liftCo;
    private String gm;
    private String sharmaLogin;
    private String taj;
    private String lobbyAc;
    private String roofAc;
    private UUID taraId;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE service_contracts, notifications, email_outbox, work_order_assignments, work_orders, "
                + "service_requests, tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, "
                + "users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant lift = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        taraId = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(lift, "anu@liftco.in", UserRole.ADMIN);
        manager = login("coolair", "ravi@coolair.in");
        liftCo = login("liftco", "anu@liftco.in");
        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        String sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"Sharma household\"}"));
        lobbyAc = id(send(manager, "/api/v1/assets", "{\"customerId\":\"%s\",\"name\":\"Lobby AC\",\"category\":\"HVAC\"}".formatted(taj)));
        roofAc = id(send(manager, "/api/v1/assets", "{\"customerId\":\"%s\",\"name\":\"Roof chiller\",\"category\":\"HVAC\"}".formatted(taj)));
        gm = customerLogin(taj, "gm@hoteltaj.in");
        sharmaLogin = customerLogin(sharma, "home@sharma.in");
    }

    @Test
    void aDueVisitBecomesOneJobForTheContractTechnicianAndTheNextDateMovesOn() throws Exception {
        String contract = id(create(TODAY.plusDays(3), 3)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value("AMC-000001"))
                .andExpect(jsonPath("$.nextVisitDate").value(TODAY.plusDays(3).toString()))
                .andExpect(jsonPath("$.assets.length()").value(2)));

        assertThat(contracts.generateDue()).isEqualTo(1);
        assertThat(contracts.generateDue()).isZero(); // running again (or on a second instance) adds nothing

        mockMvc.perform(get("/api/v1/contracts/" + contract).header("Authorization", manager))
                .andExpect(jsonPath("$.visits.length()").value(1))
                .andExpect(jsonPath("$.visits[0].visitNumber").value(1))
                .andExpect(jsonPath("$.visits[0].dueDate").value(TODAY.plusDays(3).toString()))
                .andExpect(jsonPath("$.visits[0].workOrder.name").value("WO-000001"))
                .andExpect(jsonPath("$.nextVisitDate").value(TODAY.plusDays(3).plusMonths(3).toString()));
        String job = jdbc.queryForObject("SELECT work_order_id::text FROM service_contract_visits", String.class);
        mockMvc.perform(get("/api/v1/work-orders/" + job).header("Authorization", manager))
                .andExpect(jsonPath("$.title").value("AMC visit 1: Quarterly AC service"))
                .andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.containsString("Lobby AC, Roof chiller")))
                .andExpect(jsonPath("$.customer.name").value("Hotel Taj"))
                .andExpect(jsonPath("$.assignments[0].technician.id").value(taraId.toString()))
                .andExpect(jsonPath("$.assignments[0].status").value("PENDING"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE type = 'JOB_ASSIGNED' AND recipient_id = ?",
                Integer.class, taraId)).isEqualTo(1);
    }

    @Test
    void visitsFarAwayWaitAndLaterVisitsKeepTheirDayOfMonth() throws Exception {
        String contract = id(create(TODAY.plusDays(20), 1));
        assertThat(contracts.generateDue()).isZero(); // 20 days away, lead time is 7

        // pretend two months went by: move every date of the contract back
        jdbc.update("""
                UPDATE service_contracts SET start_date = start_date - interval '2 months',
                    first_visit_date = first_visit_date - interval '2 months', next_visit_date = next_visit_date - interval '2 months'
                WHERE id = ?::uuid""", contract);
        LocalDate first = TODAY.plusDays(20).minusMonths(2);
        assertThat(contracts.generateDue()).isEqualTo(1);
        assertThat(contracts.generateDue()).isEqualTo(1); // visit 2 (first + 1 month) is due as well now
        assertThat(jdbc.queryForList("SELECT due_date FROM service_contract_visits ORDER BY visit_number", LocalDate.class))
                .containsExactly(first, first.plusMonths(1));
        assertThat(jdbc.queryForObject("SELECT next_visit_date FROM service_contracts WHERE id = ?::uuid", LocalDate.class, contract))
                .isEqualTo(first.plusMonths(2));
    }

    @Test
    void cancelledAndEndedContractsMakeNoMoreJobs() throws Exception {
        String contract = id(create(TODAY, 1));
        send(manager, "/api/v1/contracts/" + contract + "/cancel", "{\"version\":0,\"reason\":\"Customer moved\"}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(contracts.generateDue()).isZero();

        String old = id(create(TODAY, 1));
        jdbc.update("""
                UPDATE service_contracts SET start_date = ?, end_date = ?, first_visit_date = ?, next_visit_date = ?
                WHERE id = ?::uuid""", TODAY.minusYears(1), TODAY.minusDays(1), TODAY.minusYears(1), TODAY.minusDays(5), old);
        assertThat(contracts.generateDue()).isZero();
        assertThat(jdbc.queryForObject("SELECT status FROM service_contracts WHERE id = ?::uuid", String.class, old)).isEqualTo("ENDED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM work_orders", Integer.class)).isZero();
    }

    @Test
    void officeCanCreateTheNextVisitEarlyAndTheContractStopsAtItsEndDate() throws Exception {
        // a 2-month contract with a visit every month: visits on day 0 and day 0 + 1 month only
        String contract = id(send(manager, "/api/v1/contracts", body(TODAY.plusDays(30), 1, TODAY.plusDays(30), TODAY.plusDays(30).plusMonths(2).minusDays(1))));
        send(manager, "/api/v1/contracts/" + contract + "/next-visit", "{\"version\":0}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.visits.length()").value(1));
        send(manager, "/api/v1/contracts/" + contract + "/next-visit", "{\"version\":1}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.visits.length()").value(2))
                .andExpect(jsonPath("$.nextVisitDate").doesNotExist());
        send(manager, "/api/v1/contracts/" + contract + "/next-visit", "{\"version\":2}").andExpect(status().isUnprocessableContent());
    }

    @Test
    void customersSeeOnlyTheirOwnContractsAndOtherOrganizationsNothing() throws Exception {
        String contract = id(create(TODAY.plusDays(2), 6));
        mockMvc.perform(get("/api/v1/portal/contracts").header("Authorization", gm))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].reference").value("AMC-000001"));
        mockMvc.perform(get("/api/v1/portal/contracts/" + contract).header("Authorization", gm))
                .andExpect(status().isOk()).andExpect(jsonPath("$.intervalMonths").value(6));
        mockMvc.perform(get("/api/v1/portal/contracts/" + contract).header("Authorization", sharmaLogin)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/contracts").header("Authorization", sharmaLogin)).andExpect(jsonPath("$.content.length()").value(0));
        mockMvc.perform(get("/api/v1/contracts").header("Authorization", gm)).andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/contracts/" + contract).header("Authorization", liftCo)).andExpect(status().isNotFound());
        send(liftCo, "/api/v1/contracts/" + contract + "/cancel", "{\"version\":0,\"reason\":\"x\"}").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/contracts").header("Authorization", liftCo)).andExpect(jsonPath("$.content.length()").value(0));
        // LiftCo can't put CoolAir's customer or equipment on its own contract
        send(liftCo, "/api/v1/contracts", body(TODAY, 3, TODAY, TODAY.plusYears(1))).andExpect(status().isNotFound());
    }

    @Test
    void wrongDatesIntervalsEquipmentAndTechniciansAreRefused() throws Exception {
        send(manager, "/api/v1/contracts", body(TODAY, 5, TODAY, TODAY.plusYears(1))).andExpect(status().isBadRequest());
        send(manager, "/api/v1/contracts", body(TODAY, 3, TODAY, TODAY.minusDays(1))).andExpect(status().isBadRequest());
        send(manager, "/api/v1/contracts", body(TODAY.minusDays(3), 3, TODAY.minusDays(3), TODAY.plusYears(1))).andExpect(status().isBadRequest());
        String ravi = jdbc.queryForObject("SELECT id::text FROM users WHERE email = 'ravi@coolair.in'", String.class);
        send(manager, "/api/v1/contracts", body(TODAY, 3, TODAY, TODAY.plusYears(1)).replace(taraId.toString(), ravi))
                .andExpect(status().isUnprocessableContent()); // a manager is not a technician
        String otherCustomersAsset = id(send(manager, "/api/v1/assets",
                "{\"customerId\":\"%s\",\"name\":\"Home AC\",\"category\":\"HVAC\"}".formatted(
                        jdbc.queryForObject("SELECT id::text FROM customers WHERE name = 'Sharma household'", String.class))));
        send(manager, "/api/v1/contracts", body(TODAY, 3, TODAY, TODAY.plusYears(1)).replace(roofAc, otherCustomersAsset))
                .andExpect(status().isNotFound());
        String contract = id(create(TODAY.plusDays(1), 3));
        mockMvc.perform(put("/api/v1/contracts/" + contract).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Renamed\",\"assetIds\":[\"%s\"],\"version\":7}".formatted(lobbyAc)))
                .andExpect(status().isConflict());
        mockMvc.perform(put("/api/v1/contracts/" + contract).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Renamed\",\"assetIds\":[\"%s\"],\"version\":0}".formatted(lobbyAc)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.assets.length()").value(1)).andExpect(jsonPath("$.technician").doesNotExist());
    }

    // ---------------- helpers

    private ResultActions create(LocalDate firstVisit, int interval) throws Exception {
        return send(manager, "/api/v1/contracts", body(firstVisit, interval, TODAY.isBefore(firstVisit) ? TODAY : firstVisit, TODAY.plusYears(1)));
    }

    private String body(LocalDate firstVisit, int interval, LocalDate start, LocalDate end) {
        return """
                {"customerId":"%s","title":"Quarterly AC service","notes":"Clean filters, check gas.","startDate":"%s",
                 "endDate":"%s","intervalMonths":%d,"firstVisitDate":"%s","technicianId":"%s","contractValue":24000,
                 "currency":"INR","assetIds":["%s","%s"]}"""
                .formatted(taj, start, end, interval, firstVisit, taraId, lobbyAc, roofAc);
    }

    private UUID staff(Tenant tenant, String email, UserRole role) {
        return userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role)).getId();
    }

    private String login(String org, String email) throws Exception {
        return LoginHelper.bearerForTenantUser(mockMvc, org, email, PASSWORD);
    }

    private ResultActions send(String token, String path, String json) throws Exception {
        var request = post(path).header("Authorization", token);
        if (json != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json);
        }
        return mockMvc.perform(request);
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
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
