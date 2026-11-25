package com.opspilot.inventory;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;
import com.opspilot.common.security.CurrentUser;
import com.opspilot.common.security.CurrentUserProvider;
import com.opspilot.inventory.dto.InventoryViews.JobParts;
import com.opspilot.inventory.dto.InventoryViews.PartUsed;
import com.opspilot.inventory.dto.InventoryViews.Ref;
import com.opspilot.inventory.dto.StockRequests;
import com.opspilot.workorder.WorkOrderDirectory;
import com.opspilot.workorder.WorkOrderRef;

/**
 * Parts used on jobs. Lock order is always: work order row (WorkOrderDirectory.lockForPartsUse) then stock row
 * (StockLedger). Completing a job takes only the work order lock, so there is no cycle and no deadlock.
 */
@Service
public class TechnicianPartsService {

    private final InventoryService inventory;
    private final PartsDirectory partsDirectory;
    private final StockMovementRepository movements;
    private final StockLedger ledger;
    private final WorkOrderDirectory workOrders;
    private final CurrentUserProvider currentUserProvider;
    private final Clock clock;

    public TechnicianPartsService(InventoryService inventory, PartsDirectory partsDirectory,
                                  StockMovementRepository movements, StockLedger ledger, WorkOrderDirectory workOrders,
                                  CurrentUserProvider currentUserProvider, Clock clock) {
        this.inventory = inventory;
        this.partsDirectory = partsDirectory;
        this.movements = movements;
        this.ledger = ledger;
        this.workOrders = workOrders;
        this.currentUserProvider = currentUserProvider;
        this.clock = clock;
    }

    @Transactional
    public JobParts use(UUID workOrderId, StockRequests.PartsUse r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        WorkOrderRef job = workOrders.lockForPartsUse(tenantId, workOrderId, me.userId());
        Warehouse w = inventory.activeWarehouse(tenantId, r.warehouseId());
        InventoryItem i = inventory.activeItem(tenantId, r.itemId());
        ledger.apply(new StockLedger.Entry(tenantId, w.getId(), i.getId(), MovementType.ISSUE_TO_WORK_ORDER,
                r.quantity().negate(), job.id(), null, blank(r.note()), me.userId(), clock.instant()));
        return summary(tenantId, job);
    }

    /** Unused parts go back (to any active warehouse, e.g. the technician's van). Never more than the job used. */
    @Transactional
    public JobParts giveBack(UUID workOrderId, StockRequests.PartsUse r) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        WorkOrderRef job = workOrders.lockForPartsUse(tenantId, workOrderId, me.userId());
        Warehouse w = inventory.activeWarehouse(tenantId, r.warehouseId());
        InventoryItem i = inventory.item(tenantId, r.itemId());
        BigDecimal used = movements.netUseByItem(tenantId, job.id()).stream()
                .filter(u -> u.itemId().equals(i.getId())).map(StockMovementRepository.NetUse::quantity)
                .findFirst().orElse(BigDecimal.ZERO);
        if (r.quantity().compareTo(used) > 0) {
            throw new BusinessRuleViolationException("Only " + used.stripTrailingZeros().toPlainString() + " of "
                    + i.getSku() + " were used on " + job.reference() + "; cannot return "
                    + r.quantity().stripTrailingZeros().toPlainString());
        }
        ledger.apply(new StockLedger.Entry(tenantId, w.getId(), i.getId(), MovementType.RETURN_FROM_WORK_ORDER,
                r.quantity(), job.id(), null, blank(r.note()), me.userId(), clock.instant()));
        return summary(tenantId, job);
    }

    @Transactional(readOnly = true)
    public JobParts forTechnician(UUID workOrderId) {
        CurrentUser me = currentUserProvider.require();
        UUID tenantId = me.requireTenantId();
        return summary(tenantId, workOrders.requireVisibleTo(tenantId, workOrderId, me.userId()));
    }

    @Transactional(readOnly = true)
    public JobParts forStaff(UUID workOrderId) {
        UUID tenantId = currentUserProvider.require().requireTenantId();
        return summary(tenantId, workOrders.require(tenantId, workOrderId));
    }

    private JobParts summary(UUID tenantId, WorkOrderRef job) {
        List<PartUsed> parts = partsDirectory.usedOn(tenantId, job.id()).stream().map(p -> new PartUsed(
                new Ref(p.itemId(), p.sku(), p.name()), p.unit(), p.quantity(), p.unitPrice(),
                p.quantity().multiply(p.unitPrice()).setScale(2, RoundingMode.HALF_UP))).toList();
        BigDecimal total = parts.stream().map(PartUsed::lineTotal).reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new JobParts(job.id(), job.reference(), parts, total);
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
