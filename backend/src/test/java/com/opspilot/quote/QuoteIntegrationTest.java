package com.opspilot.quote;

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

/** Quotes (D-079). CoolAir: manager Ravi, technician Tara, customers Hotel Taj (GM login) and Sharma (own login). LiftCo: admin Anu. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class QuoteIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("Asia/Kolkata"));

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String tech;
    private String liftCo;
    private String gm;
    private String sharmaLogin;
    private String taj;
    private UUID taraId;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE quotes, notifications, email_outbox, work_order_assignments, work_orders, service_requests, "
                + "tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant lift = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        taraId = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(lift, "anu@liftco.in", UserRole.ADMIN);
        manager = login("coolair", "ravi@coolair.in");
        tech = login("coolair", "tara@coolair.in");
        liftCo = login("liftco", "anu@liftco.in");
        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        String sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"Sharma household\"}"));
        gm = customerLogin(taj, "gm@hoteltaj.in");
        sharmaLogin = customerLogin(sharma, "home@sharma.in");
    }

    @Test
    void officeDraftsAndSendsCustomerApprovesAndTheQuoteBecomesOneJob() throws Exception {
        String quote = id(draft(taj, TODAY.plusDays(14))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value("QT-000001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.subtotal").value(6500.00))   // 2 x 2500 + 1 x 1500
                .andExpect(jsonPath("$.taxTotal").value(1170.00))   // 18 %
                .andExpect(jsonPath("$.total").value(7670.00))
                .andExpect(jsonPath("$.lines.length()").value(2)));

        // the customer can't see a draft
        mockMvc.perform(get("/api/v1/portal/quotes/" + quote).header("Authorization", gm)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/quotes").header("Authorization", gm)).andExpect(jsonPath("$.content.length()").value(0));

        send(manager, "/api/v1/quotes/" + quote + "/send", "{\"version\":0}")
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("SENT"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE type = 'QUOTE_SENT'", Integer.class)).isEqualTo(1);
        // a sent quote can no longer be edited
        mockMvc.perform(put("/api/v1/quotes/" + quote).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(body(taj, TODAY.plusDays(14), 1)))
                .andExpect(status().isUnprocessableContent());

        mockMvc.perform(get("/api/v1/portal/quotes").header("Authorization", gm))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].reference").value("QT-000001"));
        send(gm, "/api/v1/portal/quotes/" + quote + "/approve", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedByName").value("GM"));
        send(gm, "/api/v1/portal/quotes/" + quote + "/decline", "{\"reason\":\"changed my mind\"}")
                .andExpect(status().isUnprocessableContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE type = 'QUOTE_APPROVED'", Integer.class)).isEqualTo(1);

        send(manager, "/api/v1/quotes/" + quote + "/work-order", "{\"version\":2,\"technicianIds\":[\"%s\"]}".formatted(taraId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workOrder.name").value("WO-000001"));
        String job = jdbc.queryForObject("SELECT work_order_id::text FROM quotes WHERE id = ?::uuid", String.class, quote);
        mockMvc.perform(get("/api/v1/work-orders/" + job).header("Authorization", manager))
                .andExpect(jsonPath("$.title").value("AC replacement"))
                .andExpect(jsonPath("$.description").value(org.hamcrest.Matchers.containsString("Split AC 1.5 ton x 2")))
                .andExpect(jsonPath("$.assignments[0].technician.id").value(taraId.toString()));
        send(manager, "/api/v1/quotes/" + quote + "/work-order", "{\"version\":3}").andExpect(status().isConflict());
    }

    @Test
    void customerDeclinesWithAReasonAndTheOfficeIsTold() throws Exception {
        String quote = sentQuote(taj);
        send(gm, "/api/v1/portal/quotes/" + quote + "/decline", "{\"reason\":\" \"}").andExpect(status().isBadRequest());
        send(gm, "/api/v1/portal/quotes/" + quote + "/decline", "{\"reason\":\"Too expensive\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"))
                .andExpect(jsonPath("$.declineReason").value("Too expensive"));
        assertThat(jdbc.queryForObject("SELECT body FROM notifications WHERE type = 'QUOTE_DECLINED' LIMIT 1", String.class))
                .contains("Hotel Taj declined QT-000001").contains("Too expensive");
        send(manager, "/api/v1/quotes/" + quote + "/work-order", "{\"version\":2}").andExpect(status().isUnprocessableContent());
    }

    @Test
    void otherCustomersOtherOrganizationsAndTechniciansCannotReachAQuote() throws Exception {
        String quote = sentQuote(taj);
        mockMvc.perform(get("/api/v1/portal/quotes/" + quote).header("Authorization", sharmaLogin)).andExpect(status().isNotFound());
        send(sharmaLogin, "/api/v1/portal/quotes/" + quote + "/approve", null).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/portal/quotes").header("Authorization", sharmaLogin)).andExpect(jsonPath("$.content.length()").value(0));

        mockMvc.perform(get("/api/v1/quotes/" + quote).header("Authorization", liftCo)).andExpect(status().isNotFound());
        send(liftCo, "/api/v1/quotes/" + quote + "/cancel", "{\"version\":1}").andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/quotes").header("Authorization", liftCo)).andExpect(jsonPath("$.content.length()").value(0));
        // LiftCo can't quote CoolAir's customer either
        send(liftCo, "/api/v1/quotes", body(taj, TODAY.plusDays(5), null)).andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/quotes").header("Authorization", tech)).andExpect(status().isForbidden());
        send(tech, "/api/v1/portal/quotes/" + quote + "/approve", null).andExpect(status().isForbidden());
        assertThat(jdbc.queryForObject("SELECT status FROM quotes WHERE id = ?::uuid", String.class, quote)).isEqualTo("SENT");
    }

    @Test
    void expiredOrWithdrawnQuotesCanNotBeApproved() throws Exception {
        String quote = sentQuote(taj);
        jdbc.update("UPDATE quotes SET valid_until = ? WHERE id = ?::uuid", TODAY.minusDays(1), quote);
        mockMvc.perform(get("/api/v1/portal/quotes/" + quote).header("Authorization", gm)).andExpect(jsonPath("$.expired").value(true));
        send(gm, "/api/v1/portal/quotes/" + quote + "/approve", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("expired")));

        String other = sentQuote(taj);
        send(manager, "/api/v1/quotes/" + other + "/cancel", "{\"version\":1}").andExpect(jsonPath("$.status").value("CANCELLED"));
        send(gm, "/api/v1/portal/quotes/" + other + "/approve", null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("withdrawn")));
        // a draft with a date already past can't be sent
        String late = id(draft(taj, TODAY.minusDays(2)));
        send(manager, "/api/v1/quotes/" + late + "/send", "{\"version\":0}").andExpect(status().isUnprocessableContent());
    }

    @Test
    void draftsAreEditedWithTheVersionAndTotalsAreRecalculated() throws Exception {
        String quote = id(draft(taj, TODAY.plusDays(10)));
        mockMvc.perform(put("/api/v1/quotes/" + quote).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(body(taj, TODAY.plusDays(10), 0).replace("\"quantity\":2", "\"quantity\":3")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.subtotal").value(9000.00))
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(put("/api/v1/quotes/" + quote).header("Authorization", manager).contentType(MediaType.APPLICATION_JSON)
                        .content(body(taj, TODAY.plusDays(10), 0)))
                .andExpect(status().isConflict());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM quote_lines WHERE quote_id = ?::uuid", Integer.class, quote)).isEqualTo(2);
        send(manager, "/api/v1/quotes", body(taj, TODAY.plusDays(10), null).replace("\"lines\":[", "\"lines\":[] ,\"x\":["))
                .andExpect(status().isBadRequest());
    }

    // ---------------- helpers

    private String sentQuote(String customer) throws Exception {
        String quote = id(draft(customer, TODAY.plusDays(7)));
        send(manager, "/api/v1/quotes/" + quote + "/send", "{\"version\":0}").andExpect(status().isOk());
        return quote;
    }

    private ResultActions draft(String customer, LocalDate validUntil) throws Exception {
        return send(manager, "/api/v1/quotes", body(customer, validUntil, null));
    }

    private static String body(String customer, LocalDate validUntil, Integer version) {
        return """
                {"customerId":"%s","title":"AC replacement","notes":"Includes removal of the old units.","currency":"INR",
                 "validUntil":"%s","version":%s,"lines":[
                   {"description":"Split AC 1.5 ton","quantity":2,"unitPrice":2500,"taxRate":18},
                   {"description":"Installation","quantity":1,"unitPrice":1500,"taxRate":18}]}"""
                .formatted(customer, validUntil, version == null ? "null" : version);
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
