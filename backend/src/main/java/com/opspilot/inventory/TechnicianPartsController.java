package com.opspilot.inventory;

import java.util.UUID;

import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import com.opspilot.inventory.dto.InventoryViews.JobParts;
import com.opspilot.inventory.dto.StockRequests;

/** Technician records parts on THEIR job (technician id from the token, D-033). */
@RestController
@RequestMapping("/api/v1/technician/work-orders/{id}/parts")
@PreAuthorize("hasRole('TECHNICIAN')")
public class TechnicianPartsController {

    private final TechnicianPartsService service;

    public TechnicianPartsController(TechnicianPartsService service) {
        this.service = service;
    }

    @GetMapping
    public JobParts parts(@PathVariable UUID id) {
        return service.forTechnician(id);
    }

    @PostMapping
    public JobParts use(@PathVariable UUID id, @Valid @RequestBody StockRequests.PartsUse body) {
        return service.use(id, body);
    }

    @PostMapping("/returns")
    public JobParts giveBack(@PathVariable UUID id, @Valid @RequestBody StockRequests.PartsUse body) {
        return service.giveBack(id, body);
    }
}
