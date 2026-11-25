package com.opspilot.inventory;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.ResourceNotFoundException;

/** Public API of the inventory module for billing: what a job used, and checking item ids. */
@Service
@Transactional(propagation = Propagation.MANDATORY, readOnly = true)
public class PartsDirectory {

    private final StockMovementRepository movements;
    private final InventoryItemRepository items;

    PartsDirectory(StockMovementRepository movements, InventoryItemRepository items) {
        this.movements = movements;
        this.items = items;
    }

    /** One part used on a job, net of returns, with the item's CURRENT price (the caller copies it). */
    public record UsedPart(UUID itemId, String sku, String name, String unit, BigDecimal quantity, BigDecimal unitPrice) {
    }

    public List<UsedPart> usedOn(UUID tenantId, UUID workOrderId) {
        List<StockMovementRepository.NetUse> net = movements.netUseByItem(tenantId, workOrderId).stream()
                .filter(u -> u.quantity().signum() > 0).toList();
        Map<UUID, InventoryItem> byId = items.findByTenantIdAndIdIn(tenantId,
                net.stream().map(StockMovementRepository.NetUse::itemId).toList()).stream()
                .collect(Collectors.toMap(InventoryItem::getId, Function.identity()));
        return net.stream().map(u -> {
            InventoryItem i = byId.get(u.itemId());
            return new UsedPart(i.getId(), i.getSku(), i.getName(), i.getUnit(), u.quantity(), i.getUnitPrice());
        }).sorted(Comparator.comparing(UsedPart::sku)).toList();
    }

    /** 404 if any id isn't an item of this organization. */
    public void requireItems(UUID tenantId, Collection<UUID> itemIds) {
        Set<UUID> wanted = Set.copyOf(itemIds);
        if (wanted.isEmpty()) {
            return;
        }
        Set<UUID> found = items.findByTenantIdAndIdIn(tenantId, wanted).stream().map(InventoryItem::getId)
                .collect(Collectors.toSet());
        for (UUID id : wanted) {
            if (!found.contains(id)) {
                throw new ResourceNotFoundException("Item", id);
            }
        }
    }
}
