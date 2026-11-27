package com.opspilot.inventory;

import java.net.URI;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.common.web.PageResponse;
import com.opspilot.inventory.dto.PurchasingRequests;
import com.opspilot.inventory.dto.PurchasingViews.OrderDetail;
import com.opspilot.inventory.dto.PurchasingViews.OrderSummary;
import com.opspilot.inventory.dto.PurchasingViews.ReorderSuggestion;
import com.opspilot.inventory.dto.PurchasingViews.SupplierResponse;

/** Suppliers and purchase orders: ADMIN and MANAGER (D-071). Contract: API_DOCUMENTATION.md section 12a. */
@RestController
@RequestMapping("/api/v1/purchasing")
@PreAuthorize("hasRole('MANAGER')")
public class PurchasingController {

    private final PurchasingService service;

    public PurchasingController(PurchasingService service) {
        this.service = service;
    }

    @PostMapping("/suppliers")
    public ResponseEntity<SupplierResponse> createSupplier(@Valid @RequestBody PurchasingRequests.SupplierBody body) {
        SupplierResponse s = service.createSupplier(body);
        return ResponseEntity.created(URI.create("/api/v1/purchasing/suppliers/" + s.id())).body(s);
    }

    @GetMapping("/suppliers")
    public PageResponse<SupplierResponse> suppliers(@RequestParam(required = false) SupplierStatus status,
                                                    @RequestParam(required = false) String q,
                                                    @PageableDefault(size = 20) Pageable pageable) {
        return service.listSuppliers(status, q, pageable);
    }

    @GetMapping("/suppliers/{id}")
    public SupplierResponse supplier(@PathVariable UUID id) {
        return service.getSupplier(id);
    }

    @PutMapping("/suppliers/{id}")
    public SupplierResponse updateSupplier(@PathVariable UUID id,
                                           @Valid @RequestBody PurchasingRequests.UpdateSupplier body) {
        return service.updateSupplier(id, body);
    }

    @PostMapping("/orders")
    public ResponseEntity<OrderDetail> create(@Valid @RequestBody PurchasingRequests.Order body) {
        OrderDetail o = service.create(body);
        return ResponseEntity.created(URI.create("/api/v1/purchasing/orders/" + o.id())).body(o);
    }

    @GetMapping("/orders")
    public PageResponse<OrderSummary> orders(@RequestParam(required = false) PurchaseOrderStatus status,
                                             @RequestParam(required = false) UUID supplierId,
                                             @RequestParam(required = false) String q,
                                             @PageableDefault(size = 20) Pageable pageable) {
        return service.list(status, supplierId, q, pageable);
    }

    @GetMapping("/orders/{id}")
    public OrderDetail order(@PathVariable UUID id) {
        return service.get(id);
    }

    @PutMapping("/orders/{id}")
    public OrderDetail update(@PathVariable UUID id, @Valid @RequestBody PurchasingRequests.UpdateOrder body) {
        return service.update(id, body);
    }

    @PostMapping("/orders/{id}/order")
    public OrderDetail markOrdered(@PathVariable UUID id, @Valid @RequestBody PurchasingRequests.Version body) {
        return service.markOrdered(id, body.version());
    }

    @PostMapping("/orders/{id}/cancel")
    public OrderDetail cancel(@PathVariable UUID id, @Valid @RequestBody PurchasingRequests.Version body) {
        return service.cancel(id, body.version());
    }

    @PostMapping("/orders/{id}/receipts")
    public OrderDetail receive(@PathVariable UUID id, @Valid @RequestBody PurchasingRequests.Receipt body) {
        return service.receive(id, body);
    }

    @GetMapping("/reorder-suggestions")
    public List<ReorderSuggestion> reorderSuggestions(@RequestParam(required = false) UUID warehouseId) {
        return service.reorderSuggestions(warehouseId);
    }
}
