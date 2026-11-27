package com.opspilot.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.persistence.TenantCounters;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.LikePatterns;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.inventory.dto.InventoryViews.Ref;
import com.opspilot.inventory.dto.PurchasingRequests;
import com.opspilot.inventory.dto.PurchasingViews.OrderDetail;
import com.opspilot.inventory.dto.PurchasingViews.OrderLine;
import com.opspilot.inventory.dto.PurchasingViews.OrderSummary;
import com.opspilot.inventory.dto.PurchasingViews.ReorderSuggestion;
import com.opspilot.inventory.dto.PurchasingViews.SupplierRef;
import com.opspilot.inventory.dto.PurchasingViews.SupplierResponse;

/**
 * Suppliers, purchase orders and receiving (D-071). Receiving books RECEIPT movements through the same StockLedger as
 * every other stock change, in the same transaction as the PO update, so stock and "quantity received" always agree.
 */
@Service
public class PurchasingService {

    static final String COUNTER = "PURCHASE_ORDER";
    private static final Set<String> SUPPLIER_SORT = Set.of("name", "status", "createdAt");
    private static final Set<String> ORDER_SORT = Set.of("number", "status", "expectedOn", "createdAt", "total");

    private final SupplierRepository suppliers;
    private final PurchaseOrderRepository orders;
    private final InventoryItemRepository items;
    private final WarehouseRepository warehouses;
    private final InventoryService inventory;
    private final StockLedger ledger;
    private final TenantCounters counters;
    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public PurchasingService(SupplierRepository suppliers, PurchaseOrderRepository orders,
                             InventoryItemRepository items, WarehouseRepository warehouses, InventoryService inventory,
                             StockLedger ledger, TenantCounters counters, JdbcTemplate jdbc,
                             CurrentUserProvider currentUserProvider, Clock clock) {
        this.suppliers = suppliers;
        this.orders = orders;
        this.items = items;
        this.warehouses = warehouses;
        this.inventory = inventory;
        this.ledger = ledger;
        this.counters = counters;
        this.jdbc = jdbc;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- suppliers

    @Transactional
    public SupplierResponse createSupplier(PurchasingRequests.SupplierBody r) {
        UUID tenantId = tenantId();
        if (suppliers.nameTaken(tenantId, r.name().trim(), null)) {
            throw new ConflictException("A supplier named '" + r.name().trim() + "' already exists");
        }
        return SupplierResponse.from(suppliers.saveAndFlush(Supplier.create(tenantId, r.name(), r.contactName(),
                r.email(), r.phone(), r.address(), r.taxId())));
    }

    @Transactional(readOnly = true)
    public PageResponse<SupplierResponse> listSuppliers(SupplierStatus status, String q, Pageable requested) {
        Pageable pageable = Pageables.restrict(requested, SUPPLIER_SORT, Sort.by("name"));
        return PageResponse.of(suppliers.search(tenantId(), status, LikePatterns.contains(q), pageable),
                SupplierResponse::from);
    }

    @Transactional(readOnly = true)
    public SupplierResponse getSupplier(UUID id) {
        return SupplierResponse.from(supplier(tenantId(), id));
    }

    @Transactional
    public SupplierResponse updateSupplier(UUID id, PurchasingRequests.UpdateSupplier r) {
        UUID tenantId = tenantId();
        Supplier s = supplier(tenantId, id);
        checkVersion(s.getVersion(), r.version());
        if (suppliers.nameTaken(tenantId, r.name().trim(), id)) {
            throw new ConflictException("A supplier named '" + r.name().trim() + "' already exists");
        }
        s.update(r.name(), r.contactName(), r.email(), r.phone(), r.address(), r.taxId(), r.status());
        return SupplierResponse.from(suppliers.saveAndFlush(s));
    }

    // ---------------------------------------------------------------- purchase orders

    @Transactional
    public OrderDetail create(PurchasingRequests.Order r) {
        UUID tenantId = tenantId();
        validateParties(tenantId, r.supplierId(), r.warehouseId());
        List<PurchaseOrder.LineInput> lines = lines(tenantId, r.lines());
        PurchaseOrder po = PurchaseOrder.draft(tenantId, counters.next(tenantId, COUNTER), r.supplierId(),
                r.warehouseId(), r.currency(), r.expectedOn(), r.notes(), lines);
        return detail(tenantId, orders.saveAndFlush(po));
    }

    @Transactional(readOnly = true)
    public PageResponse<OrderSummary> list(PurchaseOrderStatus status, UUID supplierId, String q, Pageable requested) {
        UUID tenantId = tenantId();
        Pageable pageable = Pageables.restrict(requested, ORDER_SORT, Sort.by(Sort.Direction.DESC, "number"));
        Page<PurchaseOrder> page = orders.search(tenantId, status, supplierId, parseNumber(q), pageable);
        Map<UUID, Supplier> ss = suppliers.findByTenantIdAndIdIn(tenantId,
                        page.getContent().stream().map(PurchaseOrder::getSupplierId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Supplier::getId, Function.identity()));
        Map<UUID, Warehouse> ws = warehouses.findByTenantIdAndIdIn(tenantId,
                        page.getContent().stream().map(PurchaseOrder::getWarehouseId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(Warehouse::getId, Function.identity()));
        return PageResponse.of(page, po -> new OrderSummary(po.getId(), po.reference(),
                supplierRef(ss.get(po.getSupplierId())), warehouseRef(ws.get(po.getWarehouseId())), po.getStatus(),
                po.getCurrency(), po.getTotal(), po.getExpectedOn(), po.getOrderedAt(), po.getCreatedAt()));
    }

    @Transactional(readOnly = true)
    public OrderDetail get(UUID id) {
        UUID tenantId = tenantId();
        return detail(tenantId, order(tenantId, id));
    }

    @Transactional
    public OrderDetail update(UUID id, PurchasingRequests.UpdateOrder r) {
        UUID tenantId = tenantId();
        PurchaseOrder po = order(tenantId, id);
        checkVersion(po.getVersion(), r.version());
        validateParties(tenantId, r.supplierId(), r.warehouseId());
        po.edit(r.supplierId(), r.warehouseId(), r.currency(), r.expectedOn(), r.notes(), lines(tenantId, r.lines()));
        return detail(tenantId, orders.saveAndFlush(po));
    }

    @Transactional
    public OrderDetail markOrdered(UUID id, long version) {
        UUID tenantId = tenantId();
        PurchaseOrder po = order(tenantId, id);
        checkVersion(po.getVersion(), version);
        Supplier s = supplier(tenantId, po.getSupplierId());
        if (!s.isActive()) {
            throw new BusinessRuleViolationException("Supplier " + s.getName() + " is INACTIVE");
        }
        po.markOrdered(clock.instant());
        return detail(tenantId, orders.saveAndFlush(po));
    }

    @Transactional
    public OrderDetail cancel(UUID id, long version) {
        UUID tenantId = tenantId();
        PurchaseOrder po = order(tenantId, id);
        checkVersion(po.getVersion(), version);
        po.cancel(clock.instant());
        return detail(tenantId, orders.saveAndFlush(po));
    }

    /**
     * Goods arrived. The PO row is locked first, so two people booking the same delivery wait for each other and the
     * second one sees the updated "still to receive". One RECEIPT movement per line, all in one transaction.
     */
    @Transactional
    public OrderDetail receive(UUID id, PurchasingRequests.Receipt r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        PurchaseOrder po = orders.lockByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order", id));
        Set<UUID> seen = new HashSet<>();
        for (PurchasingRequests.ReceiptLine l : r.lines()) {
            if (!seen.add(l.lineId())) {
                throw new BusinessRuleViolationException("Line " + l.lineId() + " is listed twice");
            }
        }
        Warehouse w = inventory.activeWarehouse(tenantId, po.getWarehouseId());
        Instant at = clock.instant();
        String note = r.note() == null || r.note().isBlank() ? po.reference() : po.reference() + ": " + r.note().trim();
        for (PurchasingRequests.ReceiptLine l : r.lines()) {
            PurchaseOrderLine line = po.receive(l.lineId(), l.quantity());
            ledger.apply(new StockLedger.Entry(tenantId, w.getId(), line.getItemId(), MovementType.RECEIPT,
                    l.quantity(), null, null, po.getId(), note, me.userId(), at));
        }
        return detail(tenantId, orders.saveAndFlush(po));
    }

    // ---------------------------------------------------------------- reorder suggestions

    /** Items at or below their reorder level (reorder level > 0), per warehouse, with what is already on order. */
    @Transactional(readOnly = true)
    public List<ReorderSuggestion> reorderSuggestions(UUID warehouseId) {
        UUID tenantId = tenantId();
        List<Object> args = new ArrayList<>(List.of(tenantId, tenantId, tenantId));
        String byWarehouse = "";
        if (warehouseId != null) {
            byWarehouse = " AND w.id = ?";
            args.add(warehouseId);
        }
        return jdbc.query("""
                WITH on_order AS (
                    SELECT p.warehouse_id, l.item_id, sum(l.quantity_ordered - l.quantity_received) AS qty
                    FROM purchase_order_lines l
                    JOIN purchase_orders p ON p.tenant_id = l.tenant_id AND p.id = l.purchase_order_id
                    WHERE p.tenant_id = ? AND p.status IN ('DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED')
                    GROUP BY p.warehouse_id, l.item_id
                ), last_cost AS (
                    SELECT DISTINCT ON (l.item_id) l.item_id, l.unit_cost
                    FROM purchase_order_lines l
                    JOIN purchase_orders p ON p.tenant_id = l.tenant_id AND p.id = l.purchase_order_id
                    WHERE p.tenant_id = ? AND p.status <> 'CANCELLED'
                    ORDER BY l.item_id, p.number DESC
                )
                SELECT w.id AS w_id, w.code AS w_code, w.name AS w_name, i.id AS i_id, i.sku, i.name AS i_name, i.unit,
                       coalesce(s.quantity, 0) AS quantity, i.reorder_level, coalesce(o.qty, 0) AS on_order,
                       c.unit_cost
                FROM inventory_items i
                JOIN warehouses w ON w.tenant_id = i.tenant_id AND w.status = 'ACTIVE' AND w.type = 'WAREHOUSE'
                LEFT JOIN stock_levels s ON s.tenant_id = i.tenant_id AND s.warehouse_id = w.id AND s.item_id = i.id
                LEFT JOIN on_order o ON o.warehouse_id = w.id AND o.item_id = i.id
                LEFT JOIN last_cost c ON c.item_id = i.id
                WHERE i.tenant_id = ? AND i.status = 'ACTIVE' AND i.reorder_level > 0
                  AND coalesce(s.quantity, 0) <= i.reorder_level""" + byWarehouse + " ORDER BY w.code, i.sku",
                (rs, n) -> {
            BigDecimal quantity = rs.getBigDecimal("quantity");
            BigDecimal reorder = rs.getBigDecimal("reorder_level");
            BigDecimal onOrder = rs.getBigDecimal("on_order");
            BigDecimal suggested = reorder.multiply(BigDecimal.TWO).subtract(quantity).subtract(onOrder)
                    .max(BigDecimal.ZERO).setScale(0, RoundingMode.CEILING);
            return new ReorderSuggestion(
                    new Ref(rs.getObject("w_id", UUID.class), rs.getString("w_code"), rs.getString("w_name")),
                    new Ref(rs.getObject("i_id", UUID.class), rs.getString("sku"), rs.getString("i_name")),
                    rs.getString("unit"), quantity, reorder, onOrder, suggested, rs.getBigDecimal("unit_cost"));
        }, args.toArray());
    }

    // ---------------------------------------------------------------- helpers

    private void validateParties(UUID tenantId, UUID supplierId, UUID warehouseId) {
        Supplier s = supplier(tenantId, supplierId);
        if (!s.isActive()) {
            throw new BusinessRuleViolationException("Supplier " + s.getName() + " is INACTIVE");
        }
        inventory.activeWarehouse(tenantId, warehouseId);
    }

    private List<PurchaseOrder.LineInput> lines(UUID tenantId, List<PurchasingRequests.Line> in) {
        List<PurchaseOrder.LineInput> out = new ArrayList<>();
        for (PurchasingRequests.Line l : in) {
            inventory.activeItem(tenantId, l.itemId()); // same tenant + ACTIVE, else 404 / 422
            out.add(new PurchaseOrder.LineInput(l.itemId(), l.quantity(), l.unitCost()));
        }
        return out;
    }

    private OrderDetail detail(UUID tenantId, PurchaseOrder po) {
        Supplier s = supplier(tenantId, po.getSupplierId());
        Warehouse w = inventory.warehouse(tenantId, po.getWarehouseId());
        Map<UUID, InventoryItem> is = items.findByTenantIdAndIdIn(tenantId,
                        po.getLines().stream().map(PurchaseOrderLine::getItemId).collect(Collectors.toSet()))
                .stream().collect(Collectors.toMap(InventoryItem::getId, Function.identity()));
        List<OrderLine> lines = po.getLines().stream().map(l -> {
            InventoryItem i = is.get(l.getItemId());
            return new OrderLine(l.getId(), new Ref(i.getId(), i.getSku(), i.getName()), i.getUnit(),
                    l.getQuantityOrdered(), l.getQuantityReceived(), l.remaining(), l.getUnitCost(), l.getLineTotal());
        }).toList();
        return new OrderDetail(po.getId(), po.reference(), supplierRef(s), warehouseRef(w), po.getStatus(),
                po.getCurrency(), po.getTotal(), po.getExpectedOn(), po.getNotes(), lines, po.getOrderedAt(),
                po.getCancelledAt(), po.getCreatedAt(), po.getUpdatedAt(), po.getVersion());
    }

    private static SupplierRef supplierRef(Supplier s) {
        return new SupplierRef(s.getId(), s.getName());
    }

    private static Ref warehouseRef(Warehouse w) {
        return new Ref(w.getId(), w.getCode(), w.getName());
    }

    /** "PO-000012", "po-12" or "12" all find number 12; anything else means no number filter. */
    private static Long parseNumber(String q) {
        if (q == null || q.isBlank()) {
            return null;
        }
        String digits = q.trim().toUpperCase().replaceFirst("^PO-?", "");
        return digits.matches("\\d{1,12}") ? Long.parseLong(digits) : null;
    }

    private Supplier supplier(UUID tenantId, UUID id) {
        return suppliers.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier", id));
    }

    private PurchaseOrder order(UUID tenantId, UUID id) {
        return orders.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order", id));
    }

    private static void checkVersion(Long actual, long expected) {
        if (!Objects.equals(actual, expected)) {
            throw new ConflictException("This record was changed by someone else. Reload and try again.");
        }
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }
}
