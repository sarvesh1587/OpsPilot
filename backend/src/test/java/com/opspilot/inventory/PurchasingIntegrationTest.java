package com.opspilot.inventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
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

/** Suppliers, purchase orders, receiving into stock, reorder suggestions, concurrency and tenant isolation (D-071). */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
class PurchasingIntegrationTest {

    private static final String PASSWORD = "correct-horse-battery";

    @Autowired private MockMvc mockMvc;
    @Autowired private TenantRepository tenantRepository;
    @Autowired private UserRepository userRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbc;

    private String passwordHash;
    private String manager;
    private String technician;
    private String liftCoAdmin;
    private String store;
    private String filter;
    private String gas;
    private String supplier;

    @BeforeEach
    void setUp() throws Exception {
        jdbc.execute("TRUNCATE stock_movements, stock_levels, purchase_order_lines, purchase_orders, suppliers, "
                + "inventory_items, warehouses, tenant_counters, user_invitations, refresh_tokens, users, tenants CASCADE");
        if (passwordHash == null) {
            passwordHash = passwordEncoder.encode(PASSWORD);
        }
        Tenant coolAir = tenantRepository.save(Tenant.register("coolair", "Cool Air", "Asia/Kolkata", null, null));
        Tenant liftCo = tenantRepository.save(Tenant.register("liftco", "Lift Co", "Asia/Kolkata", null, null));
        staff(coolAir, "ravi@coolair.in", UserRole.MANAGER);
        staff(coolAir, "tara@coolair.in", UserRole.TECHNICIAN);
        staff(liftCo, "anu@liftco.in", UserRole.ADMIN);
        manager = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "ravi@coolair.in", PASSWORD);
        technician = LoginHelper.bearerForTenantUser(mockMvc, "coolair", "tara@coolair.in", PASSWORD);
        liftCoAdmin = LoginHelper.bearerForTenantUser(mockMvc, "liftco", "anu@liftco.in", PASSWORD);

        store = id(send(manager, "/api/v1/inventory/warehouses",
                "{\"code\":\"MAIN\",\"name\":\"Main store\",\"type\":\"WAREHOUSE\"}").andExpect(status().isCreated()));
        filter = item("FLT-200", "2");
        gas = item("GAS-R32", "0");
        supplier = id(send(manager, "/api/v1/purchasing/suppliers", """
                {"name":"Sharma Spares","contactName":"Mr Sharma","phone":"+91 98100 00000","taxId":"07ABCDE1234F1Z5"}
                """).andExpect(status().isCreated()));
    }

    @Test
    void suppliers() throws Exception {
        send(manager, "/api/v1/purchasing/suppliers", "{\"name\":\"sharma spares\"}").andExpect(status().isConflict());
        send(manager, "/api/v1/purchasing/suppliers", "{\"name\":\"\"}").andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/purchasing/suppliers").param("q", "sharma").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].taxId").value("07ABCDE1234F1Z5"));
        mockMvc.perform(put("/api/v1/purchasing/suppliers/" + supplier).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"name":"Sharma Spares","status":"INACTIVE","version":0}"""))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("INACTIVE"));
        // an inactive supplier gets no new orders
        send(manager, "/api/v1/purchasing/orders", order(supplier, line(filter, "5", "300"))).andExpect(status().isUnprocessableEntity());
        // technicians don't buy
        mockMvc.perform(get("/api/v1/purchasing/suppliers").header("Authorization", technician))
                .andExpect(status().isForbidden());
    }

    @Test
    void orderLifecycleRaisesStockThroughTheLedger() throws Exception {
        ResultActions created = send(manager, "/api/v1/purchasing/orders",
                order(supplier, line(filter, "10", "300.50"), line(gas, "2.5", "1200")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.number").value("PO-000001"))
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.total").value(6005.00));
        String po = id(created);
        // the same item twice is refused
        send(manager, "/api/v1/purchasing/orders", order(supplier, line(filter, "1", "1"), line(filter, "2", "1")))
                .andExpect(status().isUnprocessableEntity());
        // no receiving on a draft
        send(manager, "/api/v1/purchasing/orders/" + po + "/receipts", receipt(lineId(po, 0), "1"))
                .andExpect(status().isUnprocessableEntity());

        send(manager, "/api/v1/purchasing/orders/" + po + "/order", "{\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ORDERED"));
        // ordered lines are frozen
        mockMvc.perform(put("/api/v1/purchasing/orders/" + po).header("Authorization", manager)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(order(supplier, line(filter, "1", "1")).replace("}]", "}],\"version\":1")
                                .replaceFirst("\\}$", ",\"version\":1}")))
                .andExpect(status().is4xxClientError());

        String filterLine = lineId(po, 0);
        send(manager, "/api/v1/purchasing/orders/" + po + "/receipts", receipt(filterLine, "4"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PARTIALLY_RECEIVED"))
                .andExpect(jsonPath("$.lines[0].quantityReceived").value(4))
                .andExpect(jsonPath("$.lines[0].remaining").value(6));
        assertThat(stock(filter)).isEqualByComparingTo("4");
        assertThat(jdbc.queryForObject("SELECT count(*) FROM stock_movements WHERE purchase_order_id = ?::uuid "
                + "AND type = 'RECEIPT' AND note = 'PO-000001'", Long.class, po)).isEqualTo(1);
        // more than is still to come
        send(manager, "/api/v1/purchasing/orders/" + po + "/receipts", receipt(filterLine, "7"))
                .andExpect(status().isUnprocessableEntity());
        assertThat(stock(filter)).isEqualByComparingTo("4");
        // goods arrived, so the PO can't be cancelled any more
        send(manager, "/api/v1/purchasing/orders/" + po + "/cancel", "{\"version\":2}")
                .andExpect(status().isUnprocessableEntity());

        send(manager, "/api/v1/purchasing/orders/" + po + "/receipts", """
                {"lines":[{"lineId":"%s","quantity":6},{"lineId":"%s","quantity":2.5}],"note":"invoice 778"}
                """.formatted(filterLine, lineId(po, 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RECEIVED"));
        assertThat(stock(filter)).isEqualByComparingTo("10");
        assertThat(stock(gas)).isEqualByComparingTo("2.5");

        // a draft can be cancelled
        String other = id(send(manager, "/api/v1/purchasing/orders", order(supplier, line(filter, "1", "1"))));
        send(manager, "/api/v1/purchasing/orders/" + other + "/cancel", "{\"version\":0}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        mockMvc.perform(get("/api/v1/purchasing/orders").param("q", "po-1").header("Authorization", manager))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].supplier.name").value("Sharma Spares"));
    }

    @Test
    void reorderSuggestionsCountWhatIsAlreadyOnOrder() throws Exception {
        // FLT-200: reorder level 2, nothing in stock -> suggest 4 (back to twice the level); GAS has no level -> not listed
        mockMvc.perform(get("/api/v1/purchasing/reorder-suggestions").header("Authorization", manager))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].item.code").value("FLT-200"))
                .andExpect(jsonPath("$[0].suggested").value(4));
        send(manager, "/api/v1/purchasing/orders", order(supplier, line(filter, "3", "310"))).andExpect(status().isCreated());
        mockMvc.perform(get("/api/v1/purchasing/reorder-suggestions").header("Authorization", manager))
                .andExpect(jsonPath("$[0].onOrder").value(3))
                .andExpect(jsonPath("$[0].suggested").value(1))
                .andExpect(jsonPath("$[0].lastUnitCost").value(310));
    }

    @Test
    void twoPeopleBookingTheSameDeliveryCannotOverReceive() throws Exception {
        String po = id(send(manager, "/api/v1/purchasing/orders", order(supplier, line(filter, "5", "300"))));
        send(manager, "/api/v1/purchasing/orders/" + po + "/order", "{\"version\":0}").andExpect(status().isOk());
        String line = lineId(po, 0);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<Integer>> both = new ArrayList<>();
            for (int n = 0; n < 2; n++) {
                both.add(() -> send(manager, "/api/v1/purchasing/orders/" + po + "/receipts", receipt(line, "5"))
                        .andReturn().getResponse().getStatus());
            }
            List<Integer> codes = new ArrayList<>();
            for (Future<Integer> f : pool.invokeAll(both)) {
                codes.add(f.get());
            }
            assertThat(codes).containsExactlyInAnyOrder(200, 422);
        } finally {
            pool.shutdownNow();
        }
        assertThat(stock(filter)).isEqualByComparingTo("5");
    }

    @Test
    void anotherOrganizationCannotSeeOrUseThem() throws Exception {
        String po = id(send(manager, "/api/v1/purchasing/orders", order(supplier, line(filter, "5", "300"))));
        mockMvc.perform(get("/api/v1/purchasing/orders/" + po).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/purchasing/suppliers/" + supplier).header("Authorization", liftCoAdmin))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/v1/purchasing/orders").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.content.length()").value(0));
        mockMvc.perform(get("/api/v1/purchasing/reorder-suggestions").header("Authorization", liftCoAdmin))
                .andExpect(jsonPath("$.length()").value(0));
        send(liftCoAdmin, "/api/v1/purchasing/orders/" + po + "/order", "{\"version\":0}").andExpect(status().isNotFound());
        send(liftCoAdmin, "/api/v1/purchasing/orders/" + po + "/receipts", receipt(lineId(po, 0), "1"))
                .andExpect(status().isNotFound());
        // Cool Air's supplier, warehouse and item ids don't work in Lift Co's own order either
        send(liftCoAdmin, "/api/v1/purchasing/orders", order(supplier, line(filter, "1", "1")))
                .andExpect(status().isNotFound());
        assertThat(stock(filter)).isEqualByComparingTo("0");
    }

    // ---------------------------------------------------------------- helpers

    private void staff(Tenant tenant, String email, UserRole role) {
        userRepository.save(User.createTenantUser(tenant.getId(), email, passwordHash,
                email.substring(0, email.indexOf('@')), role));
    }

    private ResultActions send(String token, String path, String json) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private static String id(ResultActions result) throws Exception {
        return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$.id");
    }

    private String item(String sku, String reorder) throws Exception {
        return id(send(manager, "/api/v1/inventory/items",
                "{\"sku\":\"%s\",\"name\":\"Part %s\",\"unit\":\"pcs\",\"unitPrice\":500,\"reorderLevel\":%s}"
                        .formatted(sku, sku, reorder)).andExpect(status().isCreated()));
    }

    private String order(String supplierId, String... lines) {
        return "{\"supplierId\":\"%s\",\"warehouseId\":\"%s\",\"currency\":\"INR\",\"lines\":[%s]}"
                .formatted(supplierId, store, String.join(",", lines));
    }

    private static String line(String itemId, String qty, String cost) {
        return "{\"itemId\":\"%s\",\"quantity\":%s,\"unitCost\":%s}".formatted(itemId, qty, cost);
    }

    private static String receipt(String lineId, String qty) {
        return "{\"lines\":[{\"lineId\":\"%s\",\"quantity\":%s}]}".formatted(lineId, qty);
    }

    private String lineId(String po, int n) throws Exception {
        String body = mockMvc.perform(get("/api/v1/purchasing/orders/" + po).header("Authorization", manager))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.lines[" + n + "].id");
    }

    private BigDecimal stock(String itemId) {
        List<BigDecimal> q = jdbc.queryForList("SELECT quantity FROM stock_levels WHERE item_id = ?::uuid",
                BigDecimal.class, itemId);
        return q.isEmpty() ? BigDecimal.ZERO : q.getFirst();
    }
}
