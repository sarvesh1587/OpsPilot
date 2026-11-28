package com.opspilot.billing;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import com.sun.net.httpserver.HttpServer;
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
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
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
 * Online invoice payment against a FAKE Razorpay (a tiny local HTTP server): no keys, no network, no money (D-082).
 * CoolAir: manager Ravi, customers Hotel Taj (login gm) and Sharma (login home).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class OnlinePaymentIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";
    private static final String KEY_SECRET = "test-key-secret";
    private static final String WEBHOOK_SECRET = "test-webhook-secret";
    private static final HttpServer FAKE;
    private static final List<String> REQUESTS = new CopyOnWriteArrayList<>();
    private static final AtomicInteger ORDERS = new AtomicInteger();
    private static volatile int failWith = 0;

    static {
        try {
            FAKE = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        FAKE.createContext("/v1/orders", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            REQUESTS.add(ex.getRequestHeaders().getFirst("Authorization") + " " + body);
            int amount = Integer.parseInt(body.replaceAll(".*\"amount\":(\\d+).*", "$1"));
            byte[] out = failWith != 0 ? "{\"error\":{\"description\":\"down\"}}".getBytes()
                    : "{\"id\":\"order_T%d\",\"amount\":%d,\"currency\":\"INR\",\"status\":\"created\"}"
                            .formatted(ORDERS.incrementAndGet(), amount).getBytes();
            ex.sendResponseHeaders(failWith != 0 ? failWith : 200, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        FAKE.start();
    }

    @DynamicPropertySource
    static void razorpay(DynamicPropertyRegistry r) {
        r.add("opspilot.payments.razorpay.key-id", () -> "rzp_test_fake");
        r.add("opspilot.payments.razorpay.key-secret", () -> KEY_SECRET);
        r.add("opspilot.payments.razorpay.webhook-secret", () -> WEBHOOK_SECRET);
        r.add("opspilot.payments.razorpay.base-url", () -> "http://127.0.0.1:" + FAKE.getAddress().getPort());
    }

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String gm;
    private String home;
    private String invoice;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE online_payments, invoice_payments, invoice_lines, invoices, notifications, email_outbox, tenant_counters, "
                + "customer_users, customers, user_invitations, refresh_tokens, users, tenants CASCADE");
        REQUESTS.clear();
        failWith = 0;
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        userRepository.save(User.createTenantUser(coolAir.getId(), "ravi@coolair.in", passwordHash, "Ravi", UserRole.MANAGER));
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        String taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\",\"email\":\"accounts@taj.in\"}"));
        String sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"R Sharma\"}"));
        invoice = id(send(manager, "/api/v1/invoices", """
                {"customerId":"%s","currency":"INR","lines":[{"kind":"OTHER","description":"Service","quantity":1,
                 "unitPrice":100,"taxRate":18}]}""".formatted(taj)));
        send(manager, "/api/v1/invoices/" + invoice + "/issue", "{\"issueDate\":\"2026-11-25\",\"dueDate\":\"2026-12-10\",\"version\":0}")
                .andExpect(status().isOk());
        gm = customerLogin(taj, "gm@taj.in");
        home = customerLogin(sharma, "home@sharma.in");
    }

    @Test
    void theCustomerPaysTheBalanceAndItIsRecordedOnceWhicheverProofArrivesFirst() throws Exception {
        mockMvc.perform(get("/api/v1/portal/online-payments").header("Authorization", gm)).andExpect(jsonPath("$.enabled").value(true));
        String checkout = send(gm, "/api/v1/portal/invoices/" + invoice + "/online-payment", null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.keyId").value("rzp_test_fake"))
                .andExpect(jsonPath("$.amount").value(11800)) // 118.00 rupees in paise
                .andExpect(jsonPath("$.currency").value("INR"))
                .andExpect(jsonPath("$.invoiceReference").value("INV-000001"))
                .andExpect(jsonPath("$.customerName").value("Hotel Taj"))
                .andExpect(jsonPath("$.email").value("accounts@taj.in"))
                .andReturn().getResponse().getContentAsString();
        assertThat(checkout).doesNotContain(KEY_SECRET);
        String order = JsonPath.read(checkout, "$.orderId");
        assertThat(REQUESTS).singleElement().satisfies(r -> assertThat(r)
                .startsWith("Basic " + java.util.Base64.getEncoder().encodeToString(("rzp_test_fake:" + KEY_SECRET).getBytes()))
                .contains("\"amount\":11800").contains("\"receipt\":\"INV-000001\""));

        confirm(gm, order, "pay_1", RazorpayGateway.hmac(KEY_SECRET, order + "|pay_1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("PAID"));
        // the checkout handler fired twice, then the webhook came too: still one payment
        confirm(gm, order, "pay_1", RazorpayGateway.hmac(KEY_SECRET, order + "|pay_1")).andExpect(jsonPath("$.status").value("PAID"));
        webhook(captured(order, "pay_1", 11800), true).andExpect(status().isOk()).andExpect(jsonPath("$.result").value("PAID"));

        mockMvc.perform(get("/api/v1/portal/invoices/" + invoice).header("Authorization", gm))
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.balanceDue").value(0))
                .andExpect(jsonPath("$.payments.length()").value(1))
                .andExpect(jsonPath("$.payments[0].method").value("ONLINE"))
                .andExpect(jsonPath("$.payments[0].reference").value("pay_1"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE type = 'ONLINE_PAYMENT_RECEIVED'", Integer.class)).isEqualTo(1);
    }

    @Test
    void aForgedProofIsRefusedAndOnlyTheInvoiceOwnerMayPay() throws Exception {
        String order = JsonPath.read(send(gm, "/api/v1/portal/invoices/" + invoice + "/online-payment", null)
                .andReturn().getResponse().getContentAsString(), "$.orderId");
        confirm(gm, order, "pay_1", RazorpayGateway.hmac("guessed-secret", order + "|pay_1"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("PAYMENT_SIGNATURE_INVALID"));
        confirm(gm, order, "pay_2", RazorpayGateway.hmac(KEY_SECRET, order + "|pay_1")) // valid proof for another payment
                .andExpect(status().isBadRequest());
        webhook(captured(order, "pay_1", 11800), false).andExpect(status().isBadRequest());

        // another customer of the same organization: not their invoice
        send(home, "/api/v1/portal/invoices/" + invoice + "/online-payment", null).andExpect(status().isNotFound());
        confirm(home, order, "pay_1", RazorpayGateway.hmac(KEY_SECRET, order + "|pay_1")).andExpect(status().isNotFound());
        // the office doesn't use the portal endpoints, and can't type in an ONLINE payment by hand
        send(manager, "/api/v1/portal/invoices/" + invoice + "/online-payment", null).andExpect(status().isForbidden());
        send(manager, "/api/v1/invoices/" + invoice + "/payments",
                "{\"amount\":118,\"method\":\"ONLINE\",\"reference\":\"x\",\"receivedOn\":\"2026-11-25\"}").andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/portal/invoices/" + invoice).header("Authorization", gm))
                .andExpect(jsonPath("$.status").value("ISSUED")).andExpect(jsonPath("$.payments.length()").value(0));
    }

    @Test
    void theWebhookAloneIsEnoughWhenTheCustomerClosedThePage() throws Exception {
        String order = JsonPath.read(send(gm, "/api/v1/portal/invoices/" + invoice + "/online-payment", null)
                .andReturn().getResponse().getContentAsString(), "$.orderId");
        webhook(captured("order_unknown", "pay_9", 11800), true).andExpect(jsonPath("$.result").value("unknown order"));
        webhook(captured(order, "pay_9", 100), true).andExpect(jsonPath("$.result").value("amount mismatch"));
        webhook("{\"event\":\"payment.failed\",\"payload\":{}}", true).andExpect(jsonPath("$.result").value("ignored payment.failed"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM invoice_payments", Integer.class)).isZero();

        webhook(captured(order, "pay_9", 11800), true).andExpect(jsonPath("$.result").value("PAID"));
        assertThat(jdbc.queryForObject("SELECT status FROM invoices WHERE id = ?::uuid", String.class, invoice)).isEqualTo("PAID");
    }

    @Test
    void moneyThatNoLongerFitsIsNotForcedOntoTheInvoiceButFlaggedForTheOffice() throws Exception {
        String order = JsonPath.read(send(gm, "/api/v1/portal/invoices/" + invoice + "/online-payment", null)
                .andReturn().getResponse().getContentAsString(), "$.orderId");
        send(manager, "/api/v1/invoices/" + invoice + "/payments",
                "{\"amount\":50,\"method\":\"CASH\",\"receivedOn\":\"2026-11-25\"}").andExpect(status().isCreated());

        confirm(gm, order, "pay_3", RazorpayGateway.hmac(KEY_SECRET, order + "|pay_3")).andExpect(jsonPath("$.status").value("REVIEW"));
        assertThat(jdbc.queryForObject("SELECT amount_paid FROM invoices WHERE id = ?::uuid", java.math.BigDecimal.class, invoice))
                .isEqualByComparingTo("50");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE type = 'ONLINE_PAYMENT_REVIEW'", Integer.class)).isEqualTo(1);
    }

    @Test
    void whenRazorpayIsDownTheCustomerIsToldAndNothingIsStored() throws Exception {
        failWith = 500;
        send(gm, "/api/v1/portal/invoices/" + invoice + "/online-payment", null)
                .andExpect(status().isBadGateway()).andExpect(jsonPath("$.code").value("PAYMENT_PROVIDER_UNAVAILABLE"));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM online_payments", Integer.class)).isZero();
    }

    private ResultActions confirm(String token, String order, String payment, String signature) throws Exception {
        return send(token, "/api/v1/portal/invoices/" + invoice + "/online-payment/confirm",
                "{\"orderId\":\"%s\",\"paymentId\":\"%s\",\"signature\":\"%s\"}".formatted(order, payment, signature));
    }

    private static String captured(String order, String payment, long paise) {
        return """
                {"event":"payment.captured","payload":{"payment":{"entity":{"id":"%s","order_id":"%s","amount":%d,"status":"captured"}}}}"""
                .formatted(payment, order, paise);
    }

    private ResultActions webhook(String body, boolean signed) throws Exception {
        return mockMvc.perform(post("/api/v1/webhooks/razorpay").contentType(MediaType.APPLICATION_JSON).content(body)
                .header("X-Razorpay-Signature", signed ? RazorpayGateway.hmac(WEBHOOK_SECRET, body) : "bad"));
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
        String body = send(manager, "/api/v1/customers/" + customerId + "/logins", "{\"fullName\":\"GM\",\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        String raw = url.substring(url.indexOf("#token=") + "#token=".length());
        mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(raw, PASSWORD))).andExpect(status().isNoContent());
        return LoginHelper.bearerForTenantUser(mockMvc, "coolair", email, PASSWORD);
    }
}
