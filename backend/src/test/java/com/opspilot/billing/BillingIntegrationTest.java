package com.opspilot.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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

/** Billing: invoices from jobs, money rounding, numbering, partial payments, concurrency, portal, tenant isolation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class BillingIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String LABOUR = """
            {"kind":"LABOUR","description":"Labour (hours)","quantity":1.5,"unitPrice":500,"taxRate":18}""";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String taraToken;
    private String liftCoAdmin;
    private UUID tara;
    private String taj;
    private String sharma;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE invoice_payments, invoice_lines, invoices, stock_movements, stock_levels, inventory_items, "
                + "warehouses, work_order_assignments, work_orders, service_requests, tenant_counters, assets, "
                + "customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        taraToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        liftCoAdmin = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);
        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"R Sharma\"}"));
    }

    @Test
    void invoiceFromCompletedJobCopiesPartsAndPrices() throws Exception {
        String filter = item("FLT-200", "350.50");
        String job = completedJobUsing(filter, "2");

        String body = send(manager, "/api/v1/invoices/from-work-order", """
                {"workOrderId":"%s","currency":"INR","partsTaxRate":18,"lines":[%s]}""".formatted(job, LABOUR))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.number").isEmpty())
                .andExpect(jsonPath("$.customer.name").value("Hotel Taj"))
                .andExpect(jsonPath("$.workOrder.name").value("WO-000001"))
                .andExpect(jsonPath("$.lines.length()").value(2))
                .andExpect(jsonPath("$.lines[0].kind").value("PART"))
                .andExpect(jsonPath("$.lines[0].description").value("FLT-200 Part FLT-200"))
                .andExpect(jsonPath("$.lines[0].lineSubtotal").value(701.00))   // 2 x 350.50
                .andExpect(jsonPath("$.lines[0].lineTax").value(126.18))        // 18%
                .andExpect(jsonPath("$.lines[1].lineSubtotal").value(750.00))   // 1.5 h x 500
                .andExpect(jsonPath("$.lines[1].lineTax").value(135.00))
                .andExpect(jsonPath("$.subtotal").value(1451.00))
                .andExpect(jsonPath("$.taxTotal").value(261.18))
                .andExpect(jsonPath("$.total").value(1712.18))
                .andReturn().getResponse().getContentAsString();
        String invoice = JsonPath.read(body, "$.id");

        // the catalog price changes later: the invoice keeps the price it was made with
        mockMvc.perform(put("/api/v1/inventory/items/" + filter).header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"sku":"FLT-200","name":"Part FLT-200","unit":"pcs","unitPrice":999,"reorderLevel":0,
                         "status":"ACTIVE","version":0}""")).andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/invoices/" + invoice).header("Authorization", manager))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(350.50))
                .andExpect(jsonPath("$.total").value(1712.18));

        // one live invoice per job
        send(manager, "/api/v1/invoices/from-work-order", "{\"workOrderId\":\"%s\",\"currency\":\"INR\"}".formatted(job))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("WO-000001 already has an invoice (draft)"));
        // a job that isn't finished can't be invoiced
        String open = id(send(manager, "/api/v1/work-orders", jobJson()));
        send(manager, "/api/v1/invoices/from-work-order", "{\"workOrderId\":\"%s\",\"currency\":\"INR\"}".formatted(open))
                .andExpect(status().isUnprocessableContent());
        // technicians don't do billing
        send(taraToken, "/api/v1/invoices/from-work-order", "{\"workOrderId\":\"%s\",\"currency\":\"INR\"}".formatted(job))
                .andExpect(status().isForbidden());
    }

    @Test
    void amountsAreRoundedPerLineAndAddUp() throws Exception {
        send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[
                  {"kind":"OTHER","description":"Coils cleaned","quantity":3,"unitPrice":33.33,"taxRate":18},
                  {"kind":"OTHER","description":"Washer","quantity":1,"unitPrice":0.05,"taxRate":18}]}""".formatted(taj))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.lines[0].lineSubtotal").value(99.99))
                .andExpect(jsonPath("$.lines[0].lineTax").value(18.00))  // 17.9982 -> 18.00
                .andExpect(jsonPath("$.lines[1].lineTax").value(0.01))   // 0.009 -> 0.01 (HALF_UP)
                .andExpect(jsonPath("$.subtotal").value(100.04))
                .andExpect(jsonPath("$.taxTotal").value(18.01))
                .andExpect(jsonPath("$.total").value(118.05));

        send(manager, "/api/v1/invoices", "{\"customerId\":\"%s\",\"currency\":\"inr\"}".formatted(taj))
                .andExpect(status().isBadRequest());
        send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[{"kind":"OTHER","description":"x","quantity":1,
                 "unitPrice":10.555}]}""".formatted(taj)).andExpect(status().isBadRequest()); // 3 decimals in money
        send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[{"kind":"PART","description":"x","quantity":1,
                 "unitPrice":10}]}""".formatted(taj)).andExpect(status().isBadRequest()); // PART without item
    }

    @Test
    void numbersAreGivenOnlyWhenIssuedAndHaveNoGaps() throws Exception {
        String a = draft(taj, "100");
        String b = draft(taj, "200");
        String empty = id(send(manager, "/api/v1/invoices", "{\"customerId\":\"%s\",\"currency\":\"INR\"}".formatted(taj)));

        issue(b, 0).andExpect(status().isOk()).andExpect(jsonPath("$.number").value("INV-000001"))
                .andExpect(jsonPath("$.status").value("ISSUED"));
        issue(empty, 0).andExpect(status().isUnprocessableContent()); // no lines: refused, and no number used up
        issue(a, 0).andExpect(status().isOk()).andExpect(jsonPath("$.number").value("INV-000002"));

        mockMvc.perform(put("/api/v1/invoices/" + empty).header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"currency":"INR","lines":[{"kind":"OTHER","description":"Visit","quantity":1,"unitPrice":50}],
                         "version":0}""")).andExpect(status().isOk());
        issue(empty, 1).andExpect(jsonPath("$.number").value("INV-000003"));

        // issued invoices are final; stale versions and bad dates are refused
        mockMvc.perform(put("/api/v1/invoices/" + a).header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content("{\"currency\":\"INR\",\"lines\":[],\"version\":1}"))
                .andExpect(status().isUnprocessableContent());
        String c = draft(taj, "10");
        issue(c, 5).andExpect(status().isConflict());
        send(manager, "/api/v1/invoices/" + c + "/issue",
                "{\"issueDate\":\"2026-11-25\",\"dueDate\":\"2026-11-01\",\"version\":0}").andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/invoices").param("q", "inv-2").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].number").value("INV-000002"));
    }

    @Test
    void partialPaymentsUpToTheBalance() throws Exception {
        String inv = draft(taj, "1000"); // 1000 + 18% = 1180.00
        payment(inv, "100").andExpect(status().isUnprocessableContent()); // drafts take no money
        issue(inv, 0);

        payment(inv, "500").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PARTIALLY_PAID"))
                .andExpect(jsonPath("$.amountPaid").value(500.00))
                .andExpect(jsonPath("$.balanceDue").value(680.00));
        payment(inv, "700").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Payment 700 is more than the balance due 680.00"));
        payment(inv, "680.00").andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.balanceDue").value(0))
                .andExpect(jsonPath("$.payments.length()").value(2));
        payment(inv, "0.01").andExpect(status().isUnprocessableContent());
        send(manager, "/api/v1/invoices/" + inv + "/void", "{\"reason\":\"Mistake\",\"version\":3}")
                .andExpect(status().isUnprocessableContent()); // has payments

        send(manager, "/api/v1/invoices/" + inv + "/payments",
                "{\"amount\":-5,\"method\":\"CASH\",\"receivedOn\":\"2026-11-25\"}").andExpect(status().isBadRequest());
        send(manager, "/api/v1/invoices/" + inv + "/payments",
                "{\"amount\":5,\"method\":\"CASH\",\"receivedOn\":\"2099-01-01\"}").andExpect(status().isBadRequest());
    }

    /** Two cashiers record 600 on a 1000 invoice at the same moment: only one fits. */
    @Test
    void parallelPaymentsCannotExceedTheTotal() throws Exception {
        String inv = id(send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[{"kind":"OTHER","description":"AMC","quantity":1,
                 "unitPrice":1000}]}""".formatted(taj)));
        issue(inv, 0);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> both = List.of(
                    () -> payment(inv, "600").andReturn().getResponse().getStatus(),
                    () -> payment(inv, "600").andReturn().getResponse().getStatus());
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(both)) {
                statuses.add(f.get());
            }
            assertThat(statuses).containsExactlyInAnyOrder(201, 422);
        } finally {
            pool.shutdownNow();
        }
        assertThat(jdbc.queryForObject("SELECT amount_paid FROM invoices WHERE id = ?::uuid", BigDecimal.class, inv))
                .isEqualByComparingTo("600");
        assertThat(jdbc.queryForObject("SELECT sum(amount) FROM invoice_payments", BigDecimal.class))
                .isEqualByComparingTo("600");
    }

    @Test
    void voidingKeepsTheNumberAndFreesTheJob() throws Exception {
        String filter = item("FLT-200", "100");
        String job = completedJobUsing(filter, "1");
        String inv = id(send(manager, "/api/v1/invoices/from-work-order",
                "{\"workOrderId\":\"%s\",\"currency\":\"INR\"}".formatted(job)));
        issue(inv, 0);

        send(manager, "/api/v1/invoices/" + inv + "/void", "{\"reason\":\"\",\"version\":1}").andExpect(status().isBadRequest());
        send(manager, "/api/v1/invoices/" + inv + "/void", "{\"reason\":\"Wrong customer contact\",\"version\":1}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VOID"))
                .andExpect(jsonPath("$.number").value("INV-000001"))
                .andExpect(jsonPath("$.balanceDue").value(0));
        // the job can be invoiced again; the replacement gets the next number (no reuse, no gap)
        String again = id(send(manager, "/api/v1/invoices/from-work-order",
                "{\"workOrderId\":\"%s\",\"currency\":\"INR\"}".formatted(job)).andExpect(status().isCreated()));
        issue(again, 0).andExpect(jsonPath("$.number").value("INV-000002"));
        payment(inv, "1").andExpect(status().isUnprocessableContent());
    }

    @Test
    void databaseGuardsTheMoneyRules() throws Exception {
        String inv = draft(taj, "100");
        issue(inv, 0);
        payment(inv, "18");

        assertThatThrownBy(() -> jdbc.update("UPDATE invoice_payments SET amount = 1")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM invoice_payments")).hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("UPDATE invoices SET amount_paid = total + 1"))
                .hasMessageContaining("ck_invoices_amounts");
        assertThatThrownBy(() -> jdbc.update("UPDATE invoices SET status = 'PAID'"))
                .hasMessageContaining("ck_invoices_paid_status");
        assertThatThrownBy(() -> jdbc.update("UPDATE invoices SET total = total + 1"))
                .hasMessageContaining("ck_invoices_amounts"); // total must equal subtotal + tax
    }

    @Test
    void customersSeeOnlyTheirIssuedInvoices() throws Exception {
        String issued = draft(taj, "100");
        issue(issued, 0);
        payment(issued, "18");
        draft(taj, "50");                       // a draft: never shown to the customer
        String sharmas = draft(sharma, "70");
        issue(sharmas, 0);
        String gm = customerLogin(taj, "gm@taj.in");

        mockMvc.perform(get("/api/v1/portal/invoices").header("Authorization", gm))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].number").value("INV-000001"))
                .andExpect(jsonPath("$.content[0].balanceDue").value(100.00));
        mockMvc.perform(get("/api/v1/portal/invoices/" + issued).header("Authorization", gm))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lines.length()").value(1))
                .andExpect(jsonPath("$.payments[0].amount").value(18.00))
                .andExpect(jsonPath("$.payments[0].recordedBy").doesNotExist())
                .andExpect(jsonPath("$.payments[0].note").doesNotExist())
                .andExpect(jsonPath("$.version").doesNotExist());
        mockMvc.perform(get("/api/v1/portal/invoices/" + sharmas).header("Authorization", gm))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/invoices").header("Authorization", gm)).andExpect(status().isForbidden());
    }

    @Test
    void overdueFilter() throws Exception {
        String late = draft(taj, "10");
        send(manager, "/api/v1/invoices/" + late + "/issue",
                "{\"issueDate\":\"2026-01-01\",\"dueDate\":\"2026-01-31\",\"version\":0}").andExpect(status().isOk());
        String notYet = draft(taj, "10");
        send(manager, "/api/v1/invoices/" + notYet + "/issue",
                "{\"issueDate\":\"2026-11-01\",\"dueDate\":\"2099-12-31\",\"version\":0}").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/invoices").param("overdue", "true").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].id").value(late))
                .andExpect(jsonPath("$.content[0].overdue").value(true));
    }

    @Test
    void organizationsCannotTouchEachOthersInvoices() throws Exception {
        String filter = item("FLT-200", "100");
        String job = completedJobUsing(filter, "1");
        String inv = draft(taj, "100");
        issue(inv, 0);
        String liftCustomer = id(send(liftCoAdmin, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Tower One\"}"));

        mockMvc.perform(get("/api/v1/invoices/" + inv).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/invoices/" + inv + "/payments",
                "{\"amount\":1,\"method\":\"CASH\",\"receivedOn\":\"2026-11-25\"}").andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/invoices/" + inv + "/void", "{\"reason\":\"x\",\"version\":1}")
                .andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/invoices/from-work-order",
                "{\"workOrderId\":\"%s\",\"currency\":\"INR\"}".formatted(job)).andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/invoices", "{\"customerId\":\"%s\",\"currency\":\"INR\"}".formatted(taj))
                .andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[{"kind":"PART","itemId":"%s","description":"x",
                 "quantity":1,"unitPrice":1}]}""".formatted(liftCustomer, filter)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/invoices").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_payments", Integer.class)).isZero();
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

    private String item(String sku, String price) throws Exception {
        return id(send(manager, "/api/v1/inventory/items",
                "{\"sku\":\"%s\",\"name\":\"Part %s\",\"unit\":\"pcs\",\"unitPrice\":%s}".formatted(sku, sku, price))
                .andExpect(status().isCreated()));
    }

    private String jobJson() {
        return """
                {"customerId":"%s","title":"Filter change","description":"Replace filter","priority":"MEDIUM",
                 "technicianIds":["%s"]}""".formatted(taj, tara);
    }

    /** Tara takes `qty` of the item from her van on a job for Hotel Taj and completes it. */
    private String completedJobUsing(String itemId, String qty) throws Exception {
        String van = id(send(manager, "/api/v1/inventory/warehouses",
                "{\"code\":\"VAN-%s\",\"name\":\"Van\",\"type\":\"VAN\"}".formatted(UUID.randomUUID().toString().substring(0, 8))));
        send(manager, "/api/v1/inventory/receipts",
                "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":10}".formatted(van, itemId))
                .andExpect(status().isCreated());
        String job = id(send(manager, "/api/v1/work-orders", jobJson()).andExpect(status().isCreated()));
        send(taraToken, "/api/v1/technician/work-orders/" + job + "/accept", "{}").andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + job + "/start", "{}").andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + job + "/parts",
                "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":%s}".formatted(van, itemId, qty))
                .andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + job + "/complete", "{\"notes\":\"Done\"}")
                .andExpect(status().isOk());
        return job;
    }

    /** Draft with one OTHER line at 18% tax. */
    private String draft(String customerId, String price) throws Exception {
        return id(send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[{"kind":"OTHER","description":"Service","quantity":1,
                 "unitPrice":%s,"taxRate":18}]}""".formatted(customerId, price)).andExpect(status().isCreated()));
    }

    private ResultActions issue(String invoiceId, long version) throws Exception {
        return send(manager, "/api/v1/invoices/" + invoiceId + "/issue",
                "{\"issueDate\":\"2026-11-25\",\"dueDate\":\"2026-12-10\",\"version\":%d}".formatted(version));
    }

    private ResultActions payment(String invoiceId, String amount) throws Exception {
        return send(manager, "/api/v1/invoices/" + invoiceId + "/payments",
                "{\"amount\":%s,\"method\":\"UPI\",\"reference\":\"UTR123\",\"receivedOn\":\"2026-11-25\"}"
                        .formatted(amount));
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
        return LoginHelper.bearerForTenantUser(mockMvc, "coolair", email, PASSWORD);
    }
}
