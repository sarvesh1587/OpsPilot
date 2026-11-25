package com.opspilot.inventory;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.inventory.dto.InventoryViews.ItemResponse;
import com.opspilot.inventory.dto.InventoryViews.JobParts;
import com.opspilot.inventory.dto.InventoryViews.Movement;
import com.opspilot.inventory.dto.InventoryViews.StockChange;
import com.opspilot.inventory.dto.InventoryViews.StockLevel;
import com.opspilot.inventory.dto.InventoryViews.WarehouseResponse;
import com.opspilot.inventory.dto.ItemRequest;
import com.opspilot.inventory.dto.StockRequests;
import com.opspilot.inventory.dto.UpdateItemRequest;
import com.opspilot.inventory.dto.UpdateWarehouseRequest;
import com.opspilot.inventory.dto.WarehouseRequest;

/**
 * Staff inventory (D-035): ADMIN/MANAGER change things; TECHNICIAN may read the catalog, warehouses and stock
 * (to see what is in their van). Contract: API_DOCUMENTATION.md section 12.
 */
@RestController
@RequestMapping("/api/v1")
@PreAuthorize("hasRole('MANAGER')")
public class InventoryController {

    private static final String READERS = "hasAnyRole('MANAGER', 'TECHNICIAN')";

    private final InventoryService service;
    private final TechnicianPartsService parts;

    public InventoryController(InventoryService service, TechnicianPartsService parts) {
        this.service = service;
        this.parts = parts;
    }

    @PostMapping("/inventory/items")
    public ResponseEntity<ItemResponse> createItem(@Valid @RequestBody ItemRequest body) {
        ItemResponse created = service.createItem(body);
        return ResponseEntity.created(URI.create("/api/v1/inventory/items/" + created.id())).body(created);
    }

    @GetMapping("/inventory/items")
    @PreAuthorize(READERS)
    public PageResponse<ItemResponse> items(@RequestParam(required = false) ItemStatus status,
                                            @RequestParam(required = false) String q,
                                            @PageableDefault(size = 20) Pageable pageable) {
        return service.listItems(status, q, pageable);
    }

    @GetMapping("/inventory/items/{id}")
    @PreAuthorize(READERS)
    public ItemResponse item(@PathVariable UUID id) {
        return service.getItem(id);
    }

    @PutMapping("/inventory/items/{id}")
    public ItemResponse updateItem(@PathVariable UUID id, @Valid @RequestBody UpdateItemRequest body) {
        return service.updateItem(id, body);
    }

    @PostMapping("/inventory/warehouses")
    public ResponseEntity<WarehouseResponse> createWarehouse(@Valid @RequestBody WarehouseRequest body) {
        WarehouseResponse created = service.createWarehouse(body);
        return ResponseEntity.created(URI.create("/api/v1/inventory/warehouses/" + created.id())).body(created);
    }

    @GetMapping("/inventory/warehouses")
    @PreAuthorize(READERS)
    public List<WarehouseResponse> warehouses() {
        return service.listWarehouses();
    }

    @GetMapping("/inventory/warehouses/{id}")
    @PreAuthorize(READERS)
    public WarehouseResponse warehouse(@PathVariable UUID id) {
        return service.getWarehouse(id);
    }

    @PutMapping("/inventory/warehouses/{id}")
    public WarehouseResponse updateWarehouse(@PathVariable UUID id, @Valid @RequestBody UpdateWarehouseRequest body) {
        return service.updateWarehouse(id, body);
    }

    @GetMapping("/inventory/stock")
    @PreAuthorize(READERS)
    public PageResponse<StockLevel> stock(@RequestParam(required = false) UUID warehouseId,
                                          @RequestParam(required = false) UUID itemId,
                                          @RequestParam(defaultValue = "false") boolean lowStock,
                                          @PageableDefault(size = 50) Pageable pageable) {
        return service.stock(warehouseId, itemId, lowStock, pageable);
    }

    @PostMapping("/inventory/receipts")
    @ResponseStatus(HttpStatus.CREATED)
    public StockChange receive(@Valid @RequestBody StockRequests.Receipt body) {
        return service.receive(body);
    }

    @PostMapping("/inventory/adjustments")
    @ResponseStatus(HttpStatus.CREATED)
    public StockChange adjust(@Valid @RequestBody StockRequests.Adjustment body) {
        return service.adjust(body);
    }

    @PostMapping("/inventory/transfers")
    @ResponseStatus(HttpStatus.CREATED)
    public StockChange transfer(@Valid @RequestBody StockRequests.Transfer body) {
        return service.transfer(body);
    }

    @GetMapping("/inventory/movements")
    public PageResponse<Movement> movements(@RequestParam(required = false) UUID itemId,
                                            @RequestParam(required = false) UUID warehouseId,
                                            @RequestParam(required = false) UUID workOrderId,
                                            @RequestParam(required = false) MovementType type,
                                            @PageableDefault(size = 50) Pageable pageable) {
        return service.movements(itemId, warehouseId, workOrderId, type, pageable);
    }

    @GetMapping("/work-orders/{id}/parts")
    public JobParts jobParts(@PathVariable UUID id) {
        return parts.forStaff(id);
    }
}
