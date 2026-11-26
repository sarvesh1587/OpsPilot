package com.opspilot.inventory;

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

/** Inventory: catalog, warehouses, the stock ledger, parts on jobs, concurrency and tenant isolation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class InventoryIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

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
    private String lalitToken;
    private UUID tara;
    private String taj;
    private String store;
    private String van;
    private String filter;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE stock_movements, stock_levels, inventory_items, warehouses, work_order_assignments, "
                + "work_orders, service_requests, tenant_counters, assets, customer_users, customers, "
                + "user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        tara = staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(coolAir, "tom@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        staff(liftCo, "lalit@liftco.in", UserRole.TECHNICIAN);
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        taraToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        tomToken = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tom@coolair.in", PASSWORD);
        liftCoAdmin = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);
        lalitToken = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "lalit@liftco.in", PASSWORD);

        taj = id(send(manager, "/api/v1/customers", "{\"type\":\"BUSINESS\",\"name\":\"Hotel Taj\"}"));
        store = warehouse(manager, "MAIN", "WAREHOUSE");
        van = warehouse(manager, "VAN-TARA", "VAN");
        filter = item(manager, "FLT-200", "350.50", "2");
    }

    @Test
    void catalogAndWarehouses() throws Exception {
        send(manager, "/api/v1/inventory/items", itemJson("flt-200", "1", "0")) // SKU is unique ignoring case
                .andExpect(status().isConflict());
        send(manager, "/api/v1/inventory/items", itemJson("BAD SKU", "1", "0")).andExpect(status().isBadRequest());
        send(manager, "/api/v1/inventory/items", itemJson("X-1", "-1", "0")).andExpect(status().isBadRequest());
        send(manager, "/api/v1/inventory/warehouses", "{\"code\":\"main\",\"name\":\"Dup\",\"type\":\"WAREHOUSE\"}")
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/v1/inventory/items").param("q", "flt").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].unitPrice").value(350.50));
        mockMvc.perform(put("/api/v1/inventory/items/" + filter).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"sku":"FLT-200","name":"Filter 200mm","unit":"pcs","unitPrice":360.00,
                                 "reorderLevel":2,"status":"ACTIVE","version":0}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.version").value(1));
        mockMvc.perform(put("/api/v1/inventory/items/" + filter).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"sku":"FLT-200","name":"Stale","unit":"pcs","unitPrice":1,
                                 "reorderLevel":2,"status":"ACTIVE","version":0}"""))
                .andExpect(status().isConflict());

        // technicians can look (what's in my van?) but not change anything
        mockMvc.perform(get("/api/v1/inventory/items/" + filter).header("Authorization", taraToken))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/inventory/warehouses").header("Authorization", taraToken))
                .andExpect(jsonPath("$.length()").value(2));
        send(taraToken, "/api/v1/inventory/items", itemJson("X-2", "1", "0")).andExpect(status().isForbidden());
        send(taraToken, "/api/v1/inventory/receipts", receipt(store, filter, "5")).andExpect(status().isForbidden());
    }

    @Test
    void receiveTransferAdjustAndHistory() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(store, filter, "10"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movements[0].type").value("RECEIPT"))
                .andExpect(jsonPath("$.movements[0].id").isNotEmpty()) // the ledger row's real id, not null
                .andExpect(jsonPath("$.movements[0].balanceAfter").value(10));
        send(manager, "/api/v1/inventory/transfers", """
                {"fromWarehouseId":"%s","toWarehouseId":"%s","itemId":"%s","quantity":4}""".formatted(store, van, filter))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movements.length()").value(2));
        assertThat(quantity(store)).isEqualByComparingTo("6");
        assertThat(quantity(van)).isEqualByComparingTo("4");
        assertThat(jdbc.queryForObject("SELECT count(DISTINCT transfer_id) FROM stock_movements WHERE transfer_id IS NOT NULL",
                Integer.class)).isEqualTo(1);

        // adjustments need a reason, can't make stock negative, and the message says what is there
        send(manager, "/api/v1/inventory/adjustments", adjustment(store, "-1", "")).andExpect(status().isBadRequest());
        send(manager, "/api/v1/inventory/adjustments", adjustment(store, "-7", "Damaged"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail").value("Not enough stock: 6 available, 7 requested"));
        send(manager, "/api/v1/inventory/adjustments", adjustment(store, "-5", "Damaged in flood"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.movements[0].balanceAfter").value(1));

        // reorder level 2: the store (1 left) is low, the van (4) is not
        mockMvc.perform(get("/api/v1/inventory/stock").param("lowStock", "true").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].warehouse.code").value("MAIN"))
                .andExpect(jsonPath("$.content[0].lowStock").value(true));
        mockMvc.perform(get("/api/v1/inventory/movements").param("itemId", filter).header("Authorization", manager))
                .andExpect(jsonPath("$.page.totalElements").value(4))
                .andExpect(jsonPath("$.content[0].item.code").value("FLT-200"));
        // the ledger explains the level: sum of changes per warehouse == current quantity
        assertThat(jdbc.queryForObject("SELECT sum(quantity_change) FROM stock_movements WHERE warehouse_id = ?::uuid",
                BigDecimal.class, store)).isEqualByComparingTo(quantity(store));
    }

    /** 5 in stock, 8 people take 1 at the same moment: exactly 5 succeed and stock ends at 0, never below. */
    @Test
    void parallelDeductionsNeverOversell() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(store, filter, "5")).andExpect(status().isCreated());

        ExecutorService pool = Executors.newFixedThreadPool(8);
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int n = 0; n < 8; n++) {
                calls.add(() -> send(manager, "/api/v1/inventory/adjustments", adjustment(store, "-1", "Used"))
                        .andReturn().getResponse().getStatus());
            }
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(calls)) {
                statuses.add(f.get());
            }
            assertThat(statuses.stream().filter(s -> s == 201).count()).isEqualTo(5);
            assertThat(statuses.stream().filter(s -> s == 422).count()).isEqualTo(3);
        } finally {
            pool.shutdownNow();
        }
        assertThat(quantity(store)).isEqualByComparingTo("0");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE type = 'ADJUSTMENT'", Integer.class))
                .isEqualTo(5);
    }

    /**
     * D-036 lock order: a transfer locks both stock rows in warehouse-id order, whatever the direction. Without that,
     * A->B and B->A at the same moment can each hold one row and wait for the other (deadlock; PostgreSQL then kills one).
     * 20 transfers each way, started together: all must succeed and the totals must be unchanged.
     */
    @Test
    void oppositeTransfersAtTheSameTimeDoNotDeadlock() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(store, filter, "100")).andExpect(status().isCreated());
        send(manager, "/api/v1/inventory/receipts", receipt(van, filter, "100")).andExpect(status().isCreated());

        int perDirection = 20;
        ExecutorService pool = Executors.newFixedThreadPool(16);
        java.util.concurrent.CountDownLatch start = new java.util.concurrent.CountDownLatch(1);
        try {
            List<Callable<Integer>> calls = new ArrayList<>();
            for (int n = 0; n < perDirection; n++) {
                calls.add(() -> transferAfter(start, store, van));
                calls.add(() -> transferAfter(start, van, store));
            }
            List<Future<Integer>> futures = new ArrayList<>();
            for (Callable<Integer> c : calls) {
                futures.add(pool.submit(c));
            }
            start.countDown();
            List<Integer> statuses = new ArrayList<>();
            for (Future<Integer> f : futures) {
                statuses.add(f.get(60, java.util.concurrent.TimeUnit.SECONDS));
            }
            assertThat(statuses).hasSize(2 * perDirection).allMatch(s -> s == 201);
        } finally {
            pool.shutdownNow();
        }
        assertThat(quantity(store)).isEqualByComparingTo("100");
        assertThat(quantity(van)).isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE type IN ('TRANSFER_OUT','TRANSFER_IN')",
                Integer.class)).isEqualTo(4 * perDirection);
    }

    private int transferAfter(java.util.concurrent.CountDownLatch start, String from, String to) throws Exception {
        start.await();
        return send(manager, "/api/v1/inventory/transfers",
                "{\"fromWarehouseId\":\"%s\",\"toWarehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":1}"
                        .formatted(from, to, filter)).andReturn().getResponse().getStatus();
    }

    @Test
    void ledgerCannotBeEditedAndStockCannotGoNegative() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(store, filter, "3")).andExpect(status().isCreated());

        assertThatThrownBy(() -> jdbc.update("UPDATE stock_movements SET quantity_change = 300"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("DELETE FROM stock_movements"))
                .hasMessageContaining("append-only");
        assertThatThrownBy(() -> jdbc.update("UPDATE stock_levels SET quantity = -1"))
                .hasMessageContaining("ck_stock_levels_not_negative");
        assertThat(quantity(store)).isEqualByComparingTo("3");
    }

    @Test
    void technicianRecordsAndReturnsPartsOnTheirJob() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(van, filter, "5"));
        String wo = job();
        tech(taraToken, wo, "accept");
        tech(taraToken, wo, "start");

        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, filter, "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reference").value("WO-000001"))
                .andExpect(jsonPath("$.parts[0].quantity").value(3));
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts/returns", parts(van, filter, "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[0].quantity").value(2))
                .andExpect(jsonPath("$.total").value(701.00)); // 2 x 350.50
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts/returns", parts(van, filter, "3"))
                .andExpect(status().isUnprocessableContent()); // only 2 were used
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, filter, "9"))
                .andExpect(status().isUnprocessableContent()); // 3 left in the van
        assertThat(quantity(van)).isEqualByComparingTo("3");

        mockMvc.perform(get("/api/v1/work-orders/" + wo + "/parts").header("Authorization", manager))
                .andExpect(jsonPath("$.parts[0].item.code").value("FLT-200"))
                .andExpect(jsonPath("$.total").value(701.00));
        mockMvc.perform(get("/api/v1/inventory/movements").param("workOrderId", wo).header("Authorization", manager))
                .andExpect(jsonPath("$.page.totalElements").value(2));

        // after completion the parts list is frozen
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/complete", "{\"notes\":\"Filter replaced\"}")
                .andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, filter, "1"))
                .andExpect(status().isUnprocessableContent());
        mockMvc.perform(get("/api/v1/technician/work-orders/" + wo + "/parts").header("Authorization", taraToken))
                .andExpect(jsonPath("$.parts[0].quantity").value(2));
    }

    @Test
    void partsOnlyByTheTechnicianOnTheJobWhileItRuns() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(van, filter, "5"));
        String wo = job();

        send(tomToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, filter, "1"))
                .andExpect(status().isNotFound()); // Tom isn't on this job
        mockMvc.perform(get("/api/v1/technician/work-orders/" + wo + "/parts").header("Authorization", tomToken))
                .andExpect(status().isNotFound());
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, filter, "1"))
                .andExpect(status().isUnprocessableContent()); // not accepted yet
        tech(taraToken, wo, "accept");
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, filter, "1"))
                .andExpect(status().isUnprocessableContent()); // accepted, but not started
        tech(taraToken, wo, "start");

        String oldPart = item(manager, "OLD-1", "10", "0");
        send(manager, "/api/v1/inventory/receipts", receipt(van, oldPart, "2"));
        mockMvc.perform(put("/api/v1/inventory/items/" + oldPart).header("Authorization", manager)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"sku":"OLD-1","name":"Old part","unit":"pcs","unitPrice":10,
                         "reorderLevel":0,"status":"INACTIVE","version":0}""")).andExpect(status().isOk());
        send(taraToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(van, oldPart, "1"))
                .andExpect(status().isUnprocessableContent());
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE work_order_id IS NOT NULL",
                Integer.class)).isZero();
    }

    @Test
    void warehouseWithStockCannotBeDeactivated() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(van, filter, "1"));
        mockMvc.perform(put("/api/v1/inventory/warehouses/" + van).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content(
                                "{\"code\":\"VAN-TARA\",\"name\":\"Van\",\"type\":\"VAN\",\"status\":\"INACTIVE\",\"version\":0}"))
                .andExpect(status().isUnprocessableContent());
        send(manager, "/api/v1/inventory/adjustments", adjustment(van, "-1", "Stock count"));
        mockMvc.perform(put("/api/v1/inventory/warehouses/" + van).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content(
                                "{\"code\":\"VAN-TARA\",\"name\":\"Van\",\"type\":\"VAN\",\"status\":\"INACTIVE\",\"version\":0}"))
                .andExpect(status().isOk());
        send(manager, "/api/v1/inventory/receipts", receipt(van, filter, "1")).andExpect(status().isUnprocessableContent());
    }

    @Test
    void organizationsCannotTouchEachOthersStock() throws Exception {
        send(manager, "/api/v1/inventory/receipts", receipt(store, filter, "5"));
        String wo = job();
        tech(taraToken, wo, "accept");
        tech(taraToken, wo, "start");
        String liftStore = warehouse(liftCoAdmin, "MAIN", "WAREHOUSE"); // same code in another org is fine
        String liftItem = item(liftCoAdmin, "FLT-200", "100", "0");

        mockMvc.perform(get("/api/v1/inventory/items/" + filter).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/inventory/warehouses/" + store).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        // CoolAir's ids in LiftCo's requests: 404, whichever half of the pair is foreign
        send(liftCoAdmin, "/api/v1/inventory/receipts", receipt(store, liftItem, "1")).andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/inventory/receipts", receipt(liftStore, filter, "1")).andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/inventory/adjustments", adjustment(store, "-5", "Steal"))
                .andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/inventory/transfers", """
                {"fromWarehouseId":"%s","toWarehouseId":"%s","itemId":"%s","quantity":1}"""
                .formatted(store, liftStore, filter)).andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/work-orders/" + wo + "/parts").header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        send(lalitToken, "/api/v1/technician/work-orders/" + wo + "/parts", parts(store, filter, "1"))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/inventory/stock").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        mockMvc.perform(get("/api/v1/inventory/movements").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.page.totalElements").value(0));
        assertThat(quantity(store)).isEqualByComparingTo("5");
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

    private String warehouse(String token, String code, String type) throws Exception {
        return id(send(token, "/api/v1/inventory/warehouses",
                "{\"code\":\"%s\",\"name\":\"%s\",\"type\":\"%s\"}".formatted(code, code, type))
                .andExpect(status().isCreated()));
    }

    private String item(String token, String sku, String price, String reorder) throws Exception {
        return id(send(token, "/api/v1/inventory/items", itemJson(sku, price, reorder)).andExpect(status().isCreated()));
    }

    private static String itemJson(String sku, String price, String reorder) {
        return "{\"sku\":\"%s\",\"name\":\"Part %s\",\"unit\":\"pcs\",\"unitPrice\":%s,\"reorderLevel\":%s}"
                .formatted(sku, sku, price, reorder);
    }

    private static String receipt(String warehouseId, String itemId, String qty) {
        return "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantity\":%s}".formatted(warehouseId, itemId, qty);
    }

    private String adjustment(String warehouseId, String change, String reason) {
        return "{\"warehouseId\":\"%s\",\"itemId\":\"%s\",\"quantityChange\":%s,\"reason\":\"%s\"}"
                .formatted(warehouseId, filter, change, reason);
    }

    private static String parts(String warehouseId, String itemId, String qty) {
        return receipt(warehouseId, itemId, qty);
    }

    private String job() throws Exception {
        return id(send(manager, "/api/v1/work-orders", """
                {"customerId":"%s","title":"Filter change","description":"Replace filter","priority":"MEDIUM",
                 "technicianIds":["%s"]}""".formatted(taj, tara)).andExpect(status().isCreated()));
    }

    private void tech(String token, String wo, String action) throws Exception {
        send(token, "/api/v1/technician/work-orders/" + wo + "/" + action, "{}").andExpect(status().isOk());
    }

    private BigDecimal quantity(String warehouseId) {
        List<BigDecimal> q = jdbc.queryForList("SELECT quantity FROM stock_levels WHERE warehouse_id = ?::uuid AND item_id = ?::uuid",
                BigDecimal.class, warehouseId, filter);
        return q.isEmpty() ? BigDecimal.ZERO : q.getFirst();
    }
}
