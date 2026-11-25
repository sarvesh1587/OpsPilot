package com.opspilot.reporting;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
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

/**
 * Reports must show exact numbers for known data. Durations are set to known values with SQL after the API created the
 * rows (the API stamps "now"); dates that matter for buckets are relative to today in the organization's time zone.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class ReportingIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final ZoneId KOLKATA = ZoneId.of("Asia/Kolkata");

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String taraToken;
    private String tomToken;
    private String liftCoAdmin;
    private UUID tara;
    private UUID tom;
    private String taj;
    private LocalDate today;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE email_outbox, notifications, invoice_payments, invoice_lines, invoices, stock_movements, "
                + "stock_levels, inventory_items, warehouses, work_order_assignments, work_orders, service_requests, "
                + "tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, users, "
                + "tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        tom = staff(coolAir, "tom@coolair.in", UserRole.TECHNICIAN);
        staff(coolAir, "tina@coolair.in", UserRole.TECHNICIAN); // no activity: not in the technician report
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        manager = login("coolair", "ravi@coolair.in");
        taraToken = login("coolair", "tara@coolair.in");
        tomToken = login("coolair", "tom@coolair.in");
        liftCoAdmin = login("liftco", "anu@liftco.in");
        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        today = LocalDate.now(KOLKATA);
    }

    @Test
    void operationsAndTechnicianReports() throws Exception {
        // service requests: 3 received, 1 approved, 1 rejected, both reviewed exactly 2 hours after arriving
        String a = request("Leak");
        String b = request("Noise");
        request("Smell");
        send(manager, "/api/v1/service-requests/" + a + "/approve", "{\"version\":0}").andExpect(status().isOk());
        send(manager, "/api/v1/service-requests/" + b + "/reject", "{\"version\":0,\"reason\":\"Duplicate\"}")
                .andExpect(status().isOk());
        jdbc.update("UPDATE service_requests SET created_at = reviewed_at - interval '2 hours' WHERE reviewed_at IS NOT NULL");

        // work orders: Tara completes two (2 h and 4 h on site, 10 h from creation), Tom has one pending, declines one
        String one = completedBy(taraToken, tara);
        String two = completedBy(taraToken, tara);
        jdbc.update("UPDATE work_orders SET started_at = completed_at - interval '2 hours', "
                + "created_at = completed_at - interval '10 hours' WHERE id = ?::uuid", one);
        jdbc.update("UPDATE work_orders SET started_at = completed_at - interval '4 hours', "
                + "created_at = completed_at - interval '10 hours' WHERE id = ?::uuid", two);
        job(tom);
        String declined = job(tom);
        send(tomToken, "/api/v1/technician/work-orders/" + declined + "/decline", "{\"reason\":\"On leave\"}")
                .andExpect(status().isOk());
        String cancelled = job(tara);
        send(manager, "/api/v1/work-orders/" + cancelled + "/cancel", "{\"version\":0,\"reason\":\"Customer away\"}")
                .andExpect(status().isOk());

        report(manager, "/api/v1/reports/operations", today.minusDays(1), today)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period.timeZone").value("Asia/Kolkata"))
                .andExpect(jsonPath("$.serviceRequests.received").value(3))
                .andExpect(jsonPath("$.serviceRequests.approved").value(1))
                .andExpect(jsonPath("$.serviceRequests.rejected").value(1))
                .andExpect(jsonPath("$.serviceRequests.avgHoursToReview").value(2.0))
                .andExpect(jsonPath("$.workOrders.created").value(5))
                .andExpect(jsonPath("$.workOrders.completed").value(2))
                .andExpect(jsonPath("$.workOrders.cancelledNow").value(1))
                .andExpect(jsonPath("$.workOrders.openNow").value(2))
                .andExpect(jsonPath("$.workOrders.inProgressNow").value(0))
                .andExpect(jsonPath("$.workOrders.avgHoursOnSite").value(3.0))
                .andExpect(jsonPath("$.workOrders.avgHoursCreatedToCompleted").value(10.0));

        report(manager, "/api/v1/reports/technicians", today.minusDays(1), today)
                .andExpect(jsonPath("$.technicians.length()").value(2))
                .andExpect(jsonPath("$.technicians[0].name").value("tara"))
                .andExpect(jsonPath("$.technicians[0].jobsCompleted").value(2))
                .andExpect(jsonPath("$.technicians[0].avgHoursOnSite").value(3.0))
                .andExpect(jsonPath("$.technicians[0].activeJobsNow").value(0))
                .andExpect(jsonPath("$.technicians[1].name").value("tom"))
                .andExpect(jsonPath("$.technicians[1].jobsCompleted").value(0))
                .andExpect(jsonPath("$.technicians[1].declined").value(1))
                .andExpect(jsonPath("$.technicians[1].activeJobsNow").value(1));

        // another organization sees only its own (empty) numbers
        report(liftCoAdmin, "/api/v1/reports/operations", today.minusDays(1), today)
                .andExpect(jsonPath("$.serviceRequests.received").value(0))
                .andExpect(jsonPath("$.workOrders.created").value(0))
                .andExpect(jsonPath("$.workOrders.avgHoursOnSite").isEmpty());
        report(liftCoAdmin, "/api/v1/reports/technicians", today.minusDays(1), today)
                .andExpect(jsonPath("$.technicians.length()").value(0));
    }

    /** 20:00 UTC on 25 Nov is 01:30 on 26 Nov in Kolkata: the job belongs to the 26th for this organization. */
    @Test
    void daysAreCountedInTheOrganizationsTimeZone() throws Exception {
        String wo = completedBy(taraToken, tara);
        jdbc.update("UPDATE work_orders SET started_at = '2026-11-25T18:00:00Z', completed_at = '2026-11-25T20:00:00Z', "
                + "created_at = '2026-11-25T17:00:00Z' WHERE id = ?::uuid", wo);

        report(manager, "/api/v1/reports/operations", LocalDate.parse("2026-11-25"), LocalDate.parse("2026-11-25"))
                .andExpect(jsonPath("$.workOrders.completed").value(0));
        report(manager, "/api/v1/reports/operations", LocalDate.parse("2026-11-26"), LocalDate.parse("2026-11-26"))
                .andExpect(jsonPath("$.workOrders.completed").value(1))
                .andExpect(jsonPath("$.workOrders.avgHoursOnSite").value(2.0));
    }

    @Test
    void revenuePerCurrencyAndMonth() throws Exception {
        String a = invoice("INR", "1000", "18", "2026-10-15", "2026-10-31"); // 1180.00
        payment(a, "500", "2026-10-20");
        payment(a, "180", "2026-11-02");
        invoice("INR", "500", "18", "2026-11-05", "2026-12-20");             // 590.00
        invoice("USD", "100", "0", "2026-11-10", "2026-11-25");              // 100.00
        String voided = invoice("INR", "999", "0", "2026-11-06", "2026-11-30");
        send(manager, "/api/v1/invoices/" + voided + "/void", "{\"reason\":\"Wrong\",\"version\":1}")
                .andExpect(status().isOk());
        draft("INR", "50"); // drafts are not revenue

        report(manager, "/api/v1/reports/revenue", LocalDate.parse("2026-10-01"), LocalDate.parse("2026-11-30"))
                .andExpect(jsonPath("$.currencies.length()").value(2))
                .andExpect(jsonPath("$.currencies[0].currency").value("INR"))
                .andExpect(jsonPath("$.currencies[0].invoicesIssued").value(2))
                .andExpect(jsonPath("$.currencies[0].invoiced").value(1770.00))
                .andExpect(jsonPath("$.currencies[0].tax").value(270.00))
                .andExpect(jsonPath("$.currencies[0].collected").value(680.00))
                .andExpect(jsonPath("$.currencies[0].months[0].month").value("2026-10"))
                .andExpect(jsonPath("$.currencies[0].months[0].invoiced").value(1180.00))
                .andExpect(jsonPath("$.currencies[0].months[0].collected").value(500.00))
                .andExpect(jsonPath("$.currencies[0].months[1].month").value("2026-11"))
                .andExpect(jsonPath("$.currencies[0].months[1].invoiced").value(590.00))
                .andExpect(jsonPath("$.currencies[0].months[1].collected").value(180.00))
                .andExpect(jsonPath("$.currencies[1].currency").value("USD"))
                .andExpect(jsonPath("$.currencies[1].invoiced").value(100.00))
                .andExpect(jsonPath("$.currencies[1].collected").value(0));
        // November only: the October invoice is out, its November payment is in
        report(manager, "/api/v1/reports/revenue", LocalDate.parse("2026-11-01"), LocalDate.parse("2026-11-30"))
                .andExpect(jsonPath("$.currencies[0].invoiced").value(590.00))
                .andExpect(jsonPath("$.currencies[0].collected").value(180.00));
        report(liftCoAdmin, "/api/v1/reports/revenue", LocalDate.parse("2026-10-01"), LocalDate.parse("2026-11-30"))
                .andExpect(jsonPath("$.currencies.length()").value(0));
    }

    @Test
    void receivablesAgingBuckets() throws Exception {
        invoice("INR", "100", "0", today.minusDays(3).toString(), today.plusDays(10).toString());   // not due
        invoice("INR", "200", "0", today.minusDays(20).toString(), today.minusDays(10).toString()); // 10 days late
        String partly = invoice("INR", "300", "0", today.minusDays(50).toString(), today.minusDays(40).toString());
        payment(partly, "120", today.minusDays(30).toString());                                    // 180 left, 40 days
        invoice("INR", "400", "0", today.minusDays(80).toString(), today.minusDays(70).toString()); // 70 days late
        invoice("INR", "500", "0", today.minusDays(130).toString(), today.minusDays(120).toString()); // 120 days late
        String paid = invoice("INR", "50", "0", today.minusDays(5).toString(), today.minusDays(1).toString());
        payment(paid, "50", today.toString());                                                     // paid: not owed

        mockMvc.perform(get("/api/v1/reports/receivables").header("Authorization", manager))
                .andExpect(jsonPath("$.asOf").value(today.toString()))
                .andExpect(jsonPath("$.currencies[0].invoices").value(5))
                .andExpect(jsonPath("$.currencies[0].outstanding").value(1380.00))
                .andExpect(jsonPath("$.currencies[0].notDue").value(100.00))
                .andExpect(jsonPath("$.currencies[0].days1To30").value(200.00))
                .andExpect(jsonPath("$.currencies[0].days31To60").value(180.00))
                .andExpect(jsonPath("$.currencies[0].days61To90").value(400.00))
                .andExpect(jsonPath("$.currencies[0].over90").value(500.00));
        mockMvc.perform(get("/api/v1/reports/receivables").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.currencies.length()").value(0));
    }

    @Test
    void inventoryValueAndMostUsedParts() throws Exception {
        String main = id(send(manager, "/api/v1/inventory/warehouses", "{\"code\":\"MAIN\",\"name\":\"Main\",\"type\":\"WAREHOUSE\"}"));
        String van = id(send(manager, "/api/v1/inventory/warehouses", "{\"code\":\"VAN-1\",\"name\":\"Van\",\"type\":\"VAN\"}"));
        id(send(manager, "/api/v1/inventory/warehouses", "{\"code\":\"SPARE\",\"name\":\"Empty\",\"type\":\"WAREHOUSE\"}"));
        String filter = item("FLT-200", "350.50");
        String gas = item("GAS-R32", "1200.00");
        receive(main, filter, "10");
        receive(van, filter, "3");
        receive(van, gas, "2.5");

        String wo = job(tara);
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/accept", "{}").andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/start", "{}").andExpect(status().isOk());
        parts(wo, "", van, filter, "3");
        parts(wo, "/returns", van, filter, "1");   // net 2 filters
        parts(wo, "", van, gas, "0.75");

        report(manager, "/api/v1/reports/inventory", today.minusDays(1), today)
                .andExpect(jsonPath("$.warehouses.length()").value(3))
                .andExpect(jsonPath("$.warehouses[0].code").value("MAIN"))
                .andExpect(jsonPath("$.warehouses[0].stockValue").value(3505.00))   // 10 x 350.50
                .andExpect(jsonPath("$.warehouses[1].code").value("SPARE"))
                .andExpect(jsonPath("$.warehouses[1].stockValue").value(0))
                .andExpect(jsonPath("$.warehouses[2].code").value("VAN-1"))
                .andExpect(jsonPath("$.warehouses[2].stockValue").value(2450.50))   // 1 x 350.50 + 1.75 x 1200
                .andExpect(jsonPath("$.mostUsedParts.length()").value(2))
                .andExpect(jsonPath("$.mostUsedParts[0].sku").value("FLT-200"))
                .andExpect(jsonPath("$.mostUsedParts[0].quantityUsed").value(2))
                .andExpect(jsonPath("$.mostUsedParts[0].valueAtCurrentPrice").value(701.00))
                .andExpect(jsonPath("$.mostUsedParts[1].sku").value("GAS-R32"))
                .andExpect(jsonPath("$.mostUsedParts[1].valueAtCurrentPrice").value(900.00));
        report(liftCoAdmin, "/api/v1/reports/inventory", today.minusDays(1), today)
                .andExpect(jsonPath("$.warehouses.length()").value(0))
                .andExpect(jsonPath("$.mostUsedParts.length()").value(0));
    }

    @Test
    void rangesAreValidatedAndReportsAreForTheOffice() throws Exception {
        report(manager, "/api/v1/reports/operations", today, today.minusDays(1)).andExpect(status().isBadRequest());
        report(manager, "/api/v1/reports/operations", today.minusDays(366), today).andExpect(status().isBadRequest());
        report(manager, "/api/v1/reports/operations", today.minusDays(365), today).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/reports/revenue").header("Authorization", manager)).andExpect(status().isBadRequest());
        report(taraToken, "/api/v1/reports/operations", today, today).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/reports/receivables").header("Authorization", taraToken))
                .andExpect(status().isForbidden());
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

    private ResultActions report(String token, String path, LocalDate from, LocalDate to) throws Exception {
        return mockMvc.perform(get(path).param("from", from.toString()).param("to", to.toString())
                .header("Authorization", token));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String request(String title) throws Exception {
        return id(send(manager, "/api/v1/service-requests", """
                {"customerId":"%s","title":"%s","description":"Reported by phone","priority":"MEDIUM"}"""
                .formatted(taj, title)).andExpect(status().isCreated()));
    }

    private String job(UUID technician) throws Exception {
        return id(send(manager, "/api/v1/work-orders", """
                {"customerId":"%s","title":"Service visit","description":"Check unit","priority":"MEDIUM",
                 "technicianIds":["%s"]}""".formatted(taj, technician)).andExpect(status().isCreated()));
    }

    private String completedBy(String token, UUID technician) throws Exception {
        String wo = job(technician);
        for (String step : new String[] {"accept", "start"}) {
            send(token, "/api/v1/technician/work-orders/" + wo + "/" + step, "{}").andExpect(status().isOk());
        }
        send(token, "/api/v1/technician/work-orders/" + wo + "/complete", "{\"notes\":\"Done\"}").andExpect(status().isOk());
        return wo;
    }

    private String draft(String currency, String price) throws Exception {
        return id(send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"%s","lines":[{"kind":"OTHER","description":"Service","quantity":1,
                 "unitPrice":%s,"taxRate":0}]}""".formatted(taj, currency, price)).andExpect(status().isCreated()));
    }

    private String invoice(String currency, String price, String taxRate, String issueDate, String dueDate)
            throws Exception {
        String id = id(send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"%s","lines":[{"kind":"OTHER","description":"Service","quantity":1,
                 "unitPrice":%s,"taxRate":%s}]}""".formatted(taj, currency, price, taxRate)).andExpect(status().isCreated()));
        send(manager, "/api/v1/invoices/" + id + "/issue",
                "{\"issueDate\":\"%s\",\"dueDate\":\"%s\",\"version\":0}".formatted(issueDate, dueDate))
                .andExpect(status().isOk());
        return id;
    }

    private void payment(String invoiceId, String amount, String receivedOn) throws Exception {
        send(manager, "/api/v1/invoices/" + invoiceId + "/payments",
                "{\"amount\":%s,\"method\":\"BANK_TRANSFER\",\"receivedOn\":\"%s\"}".formatted(amount, receivedOn))
                .andExpect(status().isCreated());
    }

    private String item(String sku, String price) throws Exception {
        return id(send(manager, "/api/v1/inventory/items",
                "{\"sku\":\"%s\",\"name\":\"%s\",\"unit\":\"pcs\",\"unitPrice\":%s}".formatted(sku, sku, price)));
    }

    private void receive(String warehouse, String item, String qty) throws Exception {
        send(manager, "/api/v1/inventory/receipts",
                "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":%s}".formatted(warehouse, item, qty))
                .andExpect(status().isCreated());
    }

    private void parts(String wo, String suffix, String warehouse, String item, String qty) throws Exception {
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts" + suffix,
                "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":%s}".formatted(warehouse, item, qty))
                .andExpect(status().isOk());
    }
}
