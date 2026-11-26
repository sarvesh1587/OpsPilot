package com.opspilot.inventory;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.exception.ConflictException;
import com.opspilot.common.exception.InvalidRequestException;
import com.opspilot.common.exception.ResourceNotFoundException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.common.web.LikePatterns;
import com.opspilot.common.web.PageResponse;
import com.opspilot.common.web.Pageables;
import com.opspilot.inventory.dto.InventoryViews.ItemResponse;
import com.opspilot.inventory.dto.InventoryViews.Movement;
import com.opspilot.inventory.dto.InventoryViews.Ref;
import com.opspilot.inventory.dto.InventoryViews.StockChange;
import com.opspilot.inventory.dto.InventoryViews.StockLevel;
import com.opspilot.inventory.dto.InventoryViews.WarehouseResponse;
import com.opspilot.inventory.dto.ItemRequest;
import com.opspilot.inventory.dto.StockRequests;
import com.opspilot.inventory.dto.UpdateItemRequest;
import com.opspilot.inventory.dto.UpdateWarehouseRequest;
import com.opspilot.inventory.dto.WarehouseRequest;

/** Staff side of inventory: catalog, warehouses, receipts, adjustments, transfers and history. Contract: API section 12. */
@Service
public class InventoryService {

    private static final Set<String> ITEM_SORT = Set.of("sku", "name", "unitPrice", "status", "createdAt");
    private static final Set<String> MOVEMENT_SORT = Set.of("createdAt");

    private final InventoryItemRepository items;
    private final WarehouseRepository warehouses;
    private final StockMovementRepository movements;
    private final StockLedger ledger;
    private final JdbcTemplate jdbc;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public InventoryService(InventoryItemRepository items, WarehouseRepository warehouses,
                            StockMovementRepository movements, StockLedger ledger, JdbcTemplate jdbc,
                            CurrentUserProvider currentUserProvider, Clock clock) {
        this.items = items;
        this.warehouses = warehouses;
        this.movements = movements;
        this.ledger = ledger;
        this.jdbc = jdbc;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    // ---------------------------------------------------------------- items

    @Transactional
    public ItemResponse createItem(ItemRequest r) {
        UUID tenantId = tenantId();
        if (items.skuTaken(tenantId, r.sku().trim(), null)) {
            throw new ConflictException("An item with SKU '" + r.sku().trim() + "' already exists");
        }
        return ItemResponse.from(items.saveAndFlush(
                InventoryItem.create(tenantId, r.sku(), r.name(), r.unit(), r.unitPrice(), r.reorderLevel())));
    }

    @Transactional(readOnly = true)
    public PageResponse<ItemResponse> listItems(ItemStatus status, String q, Pageable requested) {
        Pageable pageable = Pageables.restrict(requested, ITEM_SORT, Sort.by("name"));
        return PageResponse.of(items.search(tenantId(), status, LikePatterns.contains(q), pageable), ItemResponse::from);
    }

    @Transactional(readOnly = true)
    public ItemResponse getItem(UUID id) {
        return ItemResponse.from(item(tenantId(), id));
    }

    @Transactional
    public ItemResponse updateItem(UUID id, UpdateItemRequest r) {
        UUID tenantId = tenantId();
        InventoryItem item = item(tenantId, id);
        checkVersion(item.getVersion(), r.version());
        if (items.skuTaken(tenantId, r.sku().trim(), id)) {
            throw new ConflictException("An item with SKU '" + r.sku().trim() + "' already exists");
        }
        item.update(r.sku(), r.name(), r.unit(), r.unitPrice(), r.reorderLevel(), r.status());
        return ItemResponse.from(items.saveAndFlush(item));
    }

    // ---------------------------------------------------------------- warehouses

    @Transactional
    public WarehouseResponse createWarehouse(WarehouseRequest r) {
        UUID tenantId = tenantId();
        if (warehouses.codeTaken(tenantId, r.code().trim(), null)) {
            throw new ConflictException("A warehouse with code '" + r.code().trim() + "' already exists");
        }
        return WarehouseResponse.from(warehouses.saveAndFlush(
                Warehouse.create(tenantId, r.code(), r.name(), r.type(), r.address())));
    }

    @Transactional(readOnly = true)
    public List<WarehouseResponse> listWarehouses() {
        return warehouses.findByTenantIdOrderByNameAsc(tenantId()).stream().map(WarehouseResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public WarehouseResponse getWarehouse(UUID id) {
        return WarehouseResponse.from(warehouse(tenantId(), id));
    }

    @Transactional
    public WarehouseResponse updateWarehouse(UUID id, UpdateWarehouseRequest r) {
        UUID tenantId = tenantId();
        Warehouse w = warehouse(tenantId, id);
        checkVersion(w.getVersion(), r.version());
        if (warehouses.codeTaken(tenantId, r.code().trim(), id)) {
            throw new ConflictException("A warehouse with code '" + r.code().trim() + "' already exists");
        }
        if (w.isActive() && r.status() == WarehouseStatus.INACTIVE && ledger.hasStock(tenantId, id)) {
            throw new BusinessRuleViolationException(
                    "Warehouse " + w.getCode() + " still holds stock; transfer or adjust it to zero first");
        }
        w.update(r.code(), r.name(), r.type(), r.address(), r.status());
        return WarehouseResponse.from(warehouses.saveAndFlush(w));
    }

    // ---------------------------------------------------------------- stock changes

    @Transactional
    public StockChange receive(StockRequests.Receipt r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Warehouse w = activeWarehouse(tenantId, r.warehouseId());
        InventoryItem i = activeItem(tenantId, r.itemId());
        return change(tenantId, List.of(new StockLedger.Entry(tenantId, w.getId(), i.getId(), MovementType.RECEIPT,
                r.quantity(), null, null, blankToNull(r.note()), me.userId(), now())));
    }

    /** Adjustments are allowed on inactive items too: writing off old stock is exactly what you do before retiring it. */
    @Transactional
    public StockChange adjust(StockRequests.Adjustment r) {
        if (r.quantityChange().signum() == 0) {
            throw new InvalidRequestException("quantityChange must not be zero");
        }
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Warehouse w = warehouse(tenantId, r.warehouseId());
        InventoryItem i = item(tenantId, r.itemId());
        return change(tenantId, List.of(new StockLedger.Entry(tenantId, w.getId(), i.getId(), MovementType.ADJUSTMENT,
                r.quantityChange(), null, null, r.reason().trim(), me.userId(), now())));
    }

    /**
     * Two ledger rows sharing one transfer_id, in one transaction: both happen or neither. The two stock rows are
     * always changed in the same order (smaller warehouse id first), so two opposite transfers running at the same
     * time (A->B and B->A) can't deadlock waiting for each other's row lock.
     */
    @Transactional
    public StockChange transfer(StockRequests.Transfer r) {
        if (r.fromWarehouseId().equals(r.toWarehouseId())) {
            throw new InvalidRequestException("fromWarehouseId and toWarehouseId must be different");
        }
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        Warehouse from = activeWarehouse(tenantId, r.fromWarehouseId());
        Warehouse to = activeWarehouse(tenantId, r.toWarehouseId());
        InventoryItem i = activeItem(tenantId, r.itemId());
        UUID transferId = UUID.randomUUID();
        Instant at = now();
        String note = blankToNull(r.note());
        StockLedger.Entry out = new StockLedger.Entry(tenantId, from.getId(), i.getId(), MovementType.TRANSFER_OUT,
                r.quantity().negate(), null, transferId, note, me.userId(), at);
        StockLedger.Entry in = new StockLedger.Entry(tenantId, to.getId(), i.getId(), MovementType.TRANSFER_IN,
                r.quantity(), null, transferId, note, me.userId(), at);
        List<StockLedger.Entry> ordered = new ArrayList<>(List.of(out, in));
        ordered.sort(Comparator.comparing(StockLedger.Entry::warehouseId));
        return change(tenantId, ordered);
    }

    private StockChange change(UUID tenantId, List<StockLedger.Entry> entries) {
        List<Movement> written = new ArrayList<>();
        for (StockLedger.Entry e : entries) {
            StockLedger.Applied applied = ledger.apply(e);
            written.add(new Movement(applied.movementId(), e.type(), null, null, e.change(), applied.balanceAfter(),
                    e.workOrderId(), e.transferId(),
                    e.note(), e.by(), e.at()));
        }
        return new StockChange(withRefs(tenantId, written,
                entries.stream().map(StockLedger.Entry::warehouseId).toList(),
                entries.stream().map(StockLedger.Entry::itemId).toList()));
    }

    // ---------------------------------------------------------------- reads

    @Transactional(readOnly = true)
    public PageResponse<StockLevel> stock(UUID warehouseId, UUID itemId, boolean lowStockOnly, Pageable requested) {
        UUID tenantId = tenantId();
        int size = Math.min(requested.getPageSize(), Pageables.MAX_PAGE_SIZE);
        StringBuilder where = new StringBuilder(" WHERE s.tenant_id = ?");
        List<Object> args = new ArrayList<>(List.of(tenantId));
        if (warehouseId != null) {
            where.append(" AND s.warehouse_id = ?");
            args.add(warehouseId);
        }
        if (itemId != null) {
            where.append(" AND s.item_id = ?");
            args.add(itemId);
        }
        if (lowStockOnly) {
            where.append(" AND s.quantity <= i.reorder_level");
        }
        String from = " FROM stock_levels s JOIN inventory_items i ON i.tenant_id = s.tenant_id AND i.id = s.item_id"
                + " JOIN warehouses w ON w.tenant_id = s.tenant_id AND w.id = s.warehouse_id";
        Long total = jdbc.queryForObject("SELECT count(*)" + from + where, Long.class, args.toArray());
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(size);
        pageArgs.add((long) requested.getPageNumber() * size);
        List<StockLevel> rows = jdbc.query("""
                SELECT w.id AS w_id, w.code AS w_code, w.name AS w_name, i.id AS i_id, i.sku, i.name AS i_name, i.unit,
                       s.quantity, i.reorder_level, s.updated_at""" + from + where
                        + " ORDER BY w.code, i.sku LIMIT ? OFFSET ?",
                (rs, n) -> {
                    BigDecimal quantity = rs.getBigDecimal("quantity");
                    BigDecimal reorder = rs.getBigDecimal("reorder_level");
                    return new StockLevel(
                            new Ref(rs.getObject("w_id", UUID.class), rs.getString("w_code"), rs.getString("w_name")),
                            new Ref(rs.getObject("i_id", UUID.class), rs.getString("sku"), rs.getString("i_name")),
                            rs.getString("unit"), quantity, reorder, quantity.compareTo(reorder) <= 0,
                            rs.getObject("updated_at", java.time.OffsetDateTime.class).toInstant());
                }, pageArgs.toArray());
        Page<StockLevel> page = new PageImpl<>(rows, PageRequest.of(requested.getPageNumber(), size),
                total == null ? 0 : total);
        return PageResponse.of(page, Function.identity());
    }

    @Transactional(readOnly = true)
    public PageResponse<Movement> movements(UUID itemId, UUID warehouseId, UUID workOrderId, MovementType type,
                                            Pageable requested) {
        UUID tenantId = tenantId();
        Pageable pageable = Pageables.restrict(requested, MOVEMENT_SORT, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<StockMovement> page = movements.search(tenantId, itemId, warehouseId, workOrderId, type, pageable);
        List<Movement> raw = page.getContent().stream().map(m -> new Movement(m.getId(), m.getType(), null, null,
                m.getQuantityChange(), m.getBalanceAfter(), m.getWorkOrderId(), m.getTransferId(), m.getNote(),
                m.getCreatedBy(), m.getCreatedAt())).toList();
        List<Movement> mapped = withRefs(tenantId, raw,
                page.getContent().stream().map(StockMovement::getWarehouseId).toList(),
                page.getContent().stream().map(StockMovement::getItemId).toList());
        return PageResponse.of(new PageImpl<>(mapped, pageable, page.getTotalElements()), Function.identity());
    }

    /** Fills warehouse/item refs, one query each (no N+1). warehouseIds/itemIds are parallel to rows. */
    private List<Movement> withRefs(UUID tenantId, List<Movement> rows, List<UUID> warehouseIds, List<UUID> itemIds) {
        Map<UUID, Warehouse> ws = warehouses.findByTenantIdAndIdIn(tenantId, Set.copyOf(warehouseIds)).stream()
                .collect(Collectors.toMap(Warehouse::getId, Function.identity()));
        Map<UUID, InventoryItem> is = items.findByTenantIdAndIdIn(tenantId, Set.copyOf(itemIds)).stream()
                .collect(Collectors.toMap(InventoryItem::getId, Function.identity()));
        List<Movement> out = new ArrayList<>();
        for (int n = 0; n < rows.size(); n++) {
            Movement m = rows.get(n);
            Warehouse w = ws.get(warehouseIds.get(n));
            InventoryItem i = is.get(itemIds.get(n));
            out.add(new Movement(m.id(), m.type(), new Ref(w.getId(), w.getCode(), w.getName()),
                    new Ref(i.getId(), i.getSku(), i.getName()), m.quantityChange(), m.balanceAfter(), m.workOrderId(),
                    m.transferId(), m.note(), m.createdBy(), m.createdAt()));
        }
        return out;
    }

    // ---------------------------------------------------------------- helpers (package-visible for TechnicianPartsService)

    InventoryItem item(UUID tenantId, UUID id) {
        return items.findByIdAndTenantId(id, tenantId).orElseThrow(() -> new ResourceNotFoundException("Item", id));
    }

    Warehouse warehouse(UUID tenantId, UUID id) {
        return warehouses.findByIdAndTenantId(id, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException("Warehouse", id));
    }

    InventoryItem activeItem(UUID tenantId, UUID id) {
        InventoryItem i = item(tenantId, id);
        if (!i.isActive()) {
            throw new BusinessRuleViolationException("Item " + i.getSku() + " is INACTIVE");
        }
        return i;
    }

    Warehouse activeWarehouse(UUID tenantId, UUID id) {
        Warehouse w = warehouse(tenantId, id);
        if (!w.isActive()) {
            throw new BusinessRuleViolationException("Warehouse " + w.getCode() + " is INACTIVE");
        }
        return w;
    }

    private static void checkVersion(Long actual, long expected) {
        if (!Objects.equals(actual, expected)) {
            throw new ConflictException("This record was changed by someone else. Reload and try again.");
        }
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private Instant now() {
        return clock.instant();
    }

    private UUID tenantId() {
        return currentUserProvider.require().requireTenantId();
    }

}
