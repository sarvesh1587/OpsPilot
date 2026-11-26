package com.opspilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;
import com.jayway.jsonpath.JsonPath;
import com.opspilot.TestcontainersConfiguration;
import com.opspilot.support.LoginHelper;
import com.opspilot.tenant.Tenant;
import com.opspilot.tenant.TenantRepository;
import com.opspilot.user.User;
import com.opspilot.user.UserRepository;
import com.opspilot.user.UserRole;
import com.opspilot.workorder.WorkOrderEvents;

/** Notifications: right recipients, same-transaction outbox, email delivery with retries and no double sending. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({TestcontainersConfiguration.class, NotificationIntegrationTest.FakeMail.class})
class NotificationIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EmailDispatcher dispatcher;
    @Autowired private FakeSender sender;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private TransactionTemplate tx;

    private String passwordHash;
    private UUID coolAirId;
    private String admin;
    private String manager;
    private String taraToken;
    private String tomToken;
    private String liftCoAdmin;
    private UUID tara;
    private UUID tom;
    private String taj;
    private String sharma;

    @TestConfiguration
    static class FakeMail {
        @Bean
        @Primary
        FakeSender fakeSender() {
            return new FakeSender();
        }
    }

    /** Records instead of sending; can be told to fail like an SMTP server that is down. */
    static class FakeSender implements EmailSender {
        final ConcurrentLinkedQueue<String> sent = new ConcurrentLinkedQueue<>();
        final ConcurrentLinkedQueue<String> bodies = new ConcurrentLinkedQueue<>();
        volatile boolean failing;

        @Override
        public String channel() {
            return "LOG";
        }

        @Override
        public void send(String to, String subject, String body) {
            if (failing) {
                throw new IllegalStateException("SMTP server unavailable");
            }
            try {
                Thread.sleep(5); // long enough for two workers to overlap
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            sent.add(to + "|" + subject);
            bodies.add(body);
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE email_outbox, notifications, invoice_payments, invoice_lines, invoices, stock_movements, "
                + "stock_levels, inventory_items, warehouses, work_order_assignments, work_orders, service_requests, "
                + "tenant_counters, assets, customer_users, customers, user_invitations, refresh_tokens, users, "
                + "tenants CASCADE");
        sender.sent.clear();
        sender.bodies.clear();
        sender.failing = false;
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        coolAirId = coolAir.getId();
        staff(coolAir, "asha@coolair.in", UserRole.ADMIN);
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        tom = staff(coolAir, "tom@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        admin = login("coolair", "asha@coolair.in");
        manager = login("coolair", "ravi@coolair.in");
        taraToken = login("coolair", "tara@coolair.in");
        tomToken = login("coolair", "tom@coolair.in");
        liftCoAdmin = login("liftco", "anu@liftco.in");
        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        sharma = id(send(manager, "/api/v1/customers", "{\"type\":\"INDIVIDUAL\",\"name\":\"R Sharma\"}"));
    }

    @Test
    void techniciansHearAboutTheirJobsOnly() throws Exception {
        String wo = job(tara);
        mockMvc.perform(put("/api/v1/work-orders/" + wo + "/schedule").header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"start\":\"2026-12-01T10:00:00Z\",\"end\":\"2026-12-01T12:00:00Z\",\"version\":0}"))
                .andExpect(status().isOk());

        String body = mockMvc.perform(get("/api/v1/notifications").header("Authorization", taraToken))
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].type").value("JOB_SCHEDULED"))
                // 10:00Z is 15:30 in India: the text uses the organization's zone, not UTC
                .andExpect(jsonPath("$.content[0].body").value(
                        "WO-000001 (Service visit) is scheduled for 1 Dec 2026, 15:30-17:30 (Asia/Kolkata)."))
                .andExpect(jsonPath("$.content[1].type").value("JOB_ASSIGNED"))
                .andExpect(jsonPath("$.content[1].title").value("New job WO-000001"))
                .andExpect(jsonPath("$.content[1].link").value("/technician/jobs/" + wo))
                .andReturn().getResponse().getContentAsString();
        String first = JsonPath.read(body, "$.content[1].id");
        unread(taraToken, 2);
        unread(tomToken, 0);

        // Tom can't read or mark Tara's notification
        send(tomToken, "/api/v1/notifications/" + first + "/read", "{}").andExpect(status().isNotFound());
        send(taraToken, "/api/v1/notifications/" + first + "/read", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.readAt").isNotEmpty());
        unread(taraToken, 1);
        send(taraToken, "/api/v1/notifications/read-all", "{}").andExpect(status().isNoContent());
        unread(taraToken, 0);
        mockMvc.perform(get("/api/v1/notifications").param("unreadOnly", "true").header("Authorization", taraToken))
                .andExpect(jsonPath("$.content.length()").value(0));
    }

    @Test
    void customerLoginsHearAboutTheirRequestsJobsAndInvoices() throws Exception {
        String gm = customerLogin(taj, "gm@taj.in");
        String sharmaLogin = customerLogin(sharma, "me@sharma.in");

        String sr = id(send(gm, "/api/v1/portal/service-requests",
                "{\"title\":\"AC not cooling\",\"description\":\"Room 204\",\"priority\":\"HIGH\"}"));
        send(manager, "/api/v1/service-requests/" + sr + "/approve", "{\"version\":0}").andExpect(status().isOk());
        String wo = id(send(manager, "/api/v1/work-orders/from-service-request",
                "{\"serviceRequestId\":\"%s\",\"technicianIds\":[\"%s\"]}".formatted(sr, tara)));
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/accept", "{}").andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/start", "{}").andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/complete", "{\"notes\":\"Gas refilled\"}")
                .andExpect(status().isOk());
        String inv = id(send(manager, "/api/v1/invoices/from-work-order", """
                {"workOrderId":"%s","currency":"INR","lines":[{"kind":"LABOUR","description":"Visit","quantity":1,
                 "unitPrice":500,"taxRate":18}]}""".formatted(wo)));
        send(manager, "/api/v1/invoices/" + inv + "/issue",
                "{\"issueDate\":\"2026-11-25\",\"dueDate\":\"2026-12-10\",\"version\":0}").andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/notifications").header("Authorization", gm))
                .andExpect(jsonPath("$.content.length()").value(3))
                .andExpect(jsonPath("$.content[0].type").value("INVOICE_ISSUED"))
                .andExpect(jsonPath("$.content[0].body").value("Invoice INV-000001 for INR 590.00 is due on 2026-12-10."))
                .andExpect(jsonPath("$.content[1].type").value("JOB_COMPLETED"))
                .andExpect(jsonPath("$.content[2].type").value("SERVICE_REQUEST_APPROVED"));
        unread(sharmaLogin, 0); // another customer of the same organization hears nothing
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox WHERE to_address = 'gm@taj.in' AND kind = 'PLAIN'", Integer.class))
                .isEqualTo(3);
        // the completion notes are internal to the job screen, not copied into notifications
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications WHERE body LIKE '%Gas refilled%'",
                Integer.class)).isZero();
    }

    @Test
    void lowStockAlertsTheOfficeOncePerCrossing() throws Exception {
        String store = id(send(manager, "/api/v1/inventory/warehouses",
                "{\"code\":\"MAIN\",\"name\":\"Main\",\"type\":\"WAREHOUSE\"}"));
        String filter = id(send(manager, "/api/v1/inventory/items",
                "{\"sku\":\"FLT-200\",\"name\":\"Filter\",\"unit\":\"pcs\",\"unitPrice\":350,\"reorderLevel\":2}"));
        send(manager, "/api/v1/inventory/receipts",
                "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":5}".formatted(store, filter));
        for (String change : List.of("-2", "-1", "-1")) { // 5 -> 3 (fine) -> 2 (crosses) -> 1 (already low)
            send(manager, "/api/v1/inventory/adjustments", "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantityChange\":%s,\"reason\":\"Used\"}"
                    .formatted(store, filter, change)).andExpect(status().isCreated());
        }
        mockMvc.perform(get("/api/v1/notifications").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].body").value("FLT-200 Filter in MAIN is down to 2 (reorder level 2)."));
        unread(admin, 1);
        unread(taraToken, 0);
    }

    /** The listener runs inside the business transaction: if that rolls back, the notification and email vanish too. */
    @Test
    void rolledBackChangeLeavesNoNotification() {
        assertThatThrownBy(() -> tx.executeWithoutResult(status -> {
            events.publishEvent(new WorkOrderEvents.TechniciansAssigned(coolAirId, UUID.randomUUID(), "WO-000099",
                    "Ghost job", List.of(tara)));
            throw new IllegalStateException("business rule failed after the event");
        })).isInstanceOf(IllegalStateException.class);

        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications", Integer.class)).isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class)).isZero();

        // control: the same event in a transaction that commits does create them
        tx.executeWithoutResult(status -> events.publishEvent(new WorkOrderEvents.TechniciansAssigned(coolAirId,
                UUID.randomUUID(), "WO-000099", "Real job", List.of(tara))));
        assertThat(jdbc.queryForObject("SELECT count(*) FROM notifications", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox", Integer.class)).isEqualTo(1);
    }

    @Test
    void emailsAreRetriedWithBackoffThenGivenUp() throws Exception {
        job(tara);
        assertThat(outboxStatus()).isEqualTo("PENDING");

        sender.failing = true;
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(outboxStatus()).isEqualTo("PENDING");
        assertThat(jdbc.queryForObject("SELECT attempts FROM email_outbox", Integer.class)).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT last_error FROM email_outbox", String.class))
                .isEqualTo("IllegalStateException: SMTP server unavailable");
        assertThat(dispatcher.dispatchDue()).isZero(); // not due again for a minute

        for (int attempt = 2; attempt <= OutboxEmail.MAX_ATTEMPTS; attempt++) {
            makeDue();
            dispatcher.dispatchDue();
        }
        assertThat(outboxStatus()).isEqualTo("FAILED");
        makeDue();
        assertThat(dispatcher.dispatchDue()).isZero(); // FAILED is final (dead letter)

        mockMvc.perform(get("/api/v1/email-outbox").param("status", "FAILED").header("Authorization", admin))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].attempts").value(5))
                .andExpect(jsonPath("$.content[0].toAddress").value("tara@coolair.in"))
                .andExpect(jsonPath("$.content[0].body").doesNotExist());
        mockMvc.perform(get("/api/v1/email-outbox").header("Authorization", manager)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/email-outbox").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.content.length()").value(0));

        // the admin fixes the mail server and retries the dead-lettered email
        sender.failing = false;
        String failedId = jdbc.queryForObject("SELECT id::text FROM email_outbox", String.class);
        send(liftCoAdmin, "/api/v1/email-outbox/" + failedId + "/retry", "{}").andExpect(status().isNotFound());
        send(manager, "/api/v1/email-outbox/" + failedId + "/retry", "{}").andExpect(status().isForbidden());
        send(admin, "/api/v1/email-outbox/" + failedId + "/retry", "{}").andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.attempts").value(0));
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(outboxStatus()).isEqualTo("SENT");
        send(admin, "/api/v1/email-outbox/" + failedId + "/retry", "{}").andExpect(status().isUnprocessableContent());
        sender.sent.clear();
        jdbc.update("DELETE FROM email_outbox");

        // a working server delivers the next one; it is marked with how it went out
        job(tom);
        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT sent_via FROM email_outbox WHERE status = 'SENT'", String.class))
                .isEqualTo("LOG");
        assertThat(sender.sent).containsExactly("tom@coolair.in|OpsPilot: New job WO-000002");
    }

    /** Two app instances run the worker at the same moment: SKIP LOCKED gives each email to exactly one of them. */
    @Test
    void twoWorkersNeverSendTheSameEmail() throws Exception {
        jdbc.update("""
                INSERT INTO email_outbox (id, tenant_id, recipient_id, to_address, subject, body, status, attempts,
                                          next_attempt_at, created_at)
                SELECT gen_random_uuid(), ?, ?, 'tara@coolair.in', 'Test ' || n, 'Body', 'PENDING', 0, now(), now()
                FROM generate_series(1, 30) AS n
                """, coolAirId, tara);

        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<Integer> drain = () -> {
                int total = 0;
                int n;
                while ((n = dispatcher.dispatchDue()) > 0) {
                    total += n;
                }
                return total;
            };
            int attempted = 0;
            for (Future<Integer> f : pool.invokeAll(List.of(drain, drain))) {
                attempted += f.get();
            }
            assertThat(attempted).isEqualTo(30);
        } finally {
            pool.shutdownNow();
        }
        assertThat(sender.sent).hasSize(30).doesNotHaveDuplicates();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM email_outbox WHERE status = 'SENT'", Integer.class))
                .isEqualTo(30);
    }

    /** D-057: the invitation email gets its own one-time link at send time; the outbox never stores a token. */
    @Test
    void invitationEmailCarriesAWorkingLinkThatIsNeverStored() throws Exception {
        String response = send(admin, "/api/v1/users",
                "{\"fullName\":\"Arjun Das\",\"email\":\"arjun@coolair.in\",\"role\":\"TECHNICIAN\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String adminLinkToken = token(JsonPath.read(response, "$.invitation.setupUrl"));

        String stored = jdbc.queryForObject("SELECT body FROM email_outbox WHERE kind = 'INVITATION'", String.class);
        assertThat(stored).contains("{{SETUP_LINK}}").contains("coolair").doesNotContain(adminLinkToken);

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(sender.sent).containsExactly("arjun@coolair.in|OpsPilot: you're invited to Cool Air");
        String sentBody = sender.bodies.peek();
        String emailToken = token(sentBody.lines().filter(l -> l.contains("#token=")).findFirst().orElseThrow());
        assertThat(emailToken).isNotEqualTo(adminLinkToken);
        // still nothing usable in the database: the row keeps the placeholder, invitations keep only hashes
        assertThat(jdbc.queryForObject("SELECT body FROM email_outbox", String.class)).isEqualTo(stored);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_invitations WHERE token_hash = ?", Integer.class,
                emailToken)).isZero();

        // the emailed link activates the account; afterwards the admin's copy is refused
        accept(emailToken).andExpect(status().isNoContent());
        accept(adminLinkToken).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVITATION_INVALID"));
        login("coolair", "arjun@coolair.in");
    }

    @Test
    void invitationEmailIsCancelledWhenThePersonAlreadySetTheirPassword() throws Exception {
        String response = send(admin, "/api/v1/users",
                "{\"fullName\":\"Arjun Das\",\"email\":\"arjun@coolair.in\",\"role\":\"TECHNICIAN\"}")
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        accept(token(JsonPath.read(response, "$.invitation.setupUrl"))).andExpect(status().isNoContent());

        assertThat(dispatcher.dispatchDue()).isEqualTo(1);
        assertThat(sender.sent).isEmpty();
        assertThat(outboxStatus()).isEqualTo("CANCELLED");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM user_invitations", Integer.class)).isEqualTo(1);
    }

    private static String token(String text) {
        return text.substring(text.indexOf("#token=") + "#token=".length()).trim();
    }

    private ResultActions accept(String rawToken) throws Exception {
        return mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(rawToken, PASSWORD)));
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

    private String job(UUID technician) throws Exception {
        return id(send(manager, "/api/v1/work-orders", """
                {"customerId":"%s","title":"Service visit","description":"Check unit","priority":"MEDIUM",
                 "technicianIds":["%s"]}""".formatted(taj, technician)).andExpect(status().isCreated()));
    }

    private void unread(String token, int expected) throws Exception {
        mockMvc.perform(get("/api/v1/notifications/unread-count").header("Authorization", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unread").value(expected));
    }

    private String outboxStatus() {
        return jdbc.queryForObject("SELECT status FROM email_outbox", String.class);
    }

    private void makeDue() {
        jdbc.update("UPDATE email_outbox SET next_attempt_at = now() - interval '1 second'");
    }

    private String customerLogin(String customerId, String email) throws Exception {
        String body = send(manager, "/api/v1/customers/" + customerId + "/logins",
                "{\"fullName\":\"Customer\",\"email\":\"%s\"}".formatted(email))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String url = JsonPath.read(body, "$.invitation.setupUrl");
        String raw = url.substring(url.indexOf("#token=") + "#token=".length());
        mockMvc.perform(post("/api/v1/invitations/accept").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"%s\",\"password\":\"%s\"}".formatted(raw, PASSWORD)))
                .andExpect(status().isNoContent());
        return login("coolair", email);
    }
}
