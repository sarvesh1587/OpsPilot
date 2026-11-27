package com.opspilot.inventory;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import com.opspilot.common.exception.BusinessRuleViolationException;

/**
 * The ONLY code that changes stock_levels. Every change is one atomic SQL statement plus one ledger row, in the
 * caller's transaction (MANDATORY), so the level and its history can never disagree.
 *
 * Why plain SQL instead of "load entity, subtract, save"? Two technicians taking the last 2 filters at the same moment
 * would both read 2, both write 0 and we'd have issued 4 (lost update). "UPDATE ... SET quantity = quantity - ?
 * WHERE quantity >= ?" lets PostgreSQL decide on the current row value: the second statement waits for the first,
 * re-checks the WHERE on the new value, and updates 0 rows.
 */
@Component
@Transactional(propagation = Propagation.MANDATORY)
class StockLedger {

    private final JdbcTemplate jdbc;
    private final ApplicationEventPublisher events;
    private final io.micrometer.core.instrument.MeterRegistry metrics;

    StockLedger(JdbcTemplate jdbc, ApplicationEventPublisher events, io.micrometer.core.instrument.MeterRegistry metrics) {
        this.jdbc = jdbc;
        this.events = events;
        this.metrics = metrics;
    }

    record Entry(UUID tenantId, UUID warehouseId, UUID itemId, MovementType type, BigDecimal change, UUID workOrderId,
                 UUID transferId, UUID purchaseOrderId, String note, UUID by, Instant at) {

        /** Every movement except a receipt against a purchase order. */
        Entry(UUID tenantId, UUID warehouseId, UUID itemId, MovementType type, BigDecimal change, UUID workOrderId,
              UUID transferId, String note, UUID by, Instant at) {
            this(tenantId, warehouseId, itemId, type, change, workOrderId, transferId, null, note, by, at);
        }
    }

    /** Applies the change and writes the ledger row. Returns the new balance. 422 if stock would go below zero. */
    /** The ledger row written: its id and the stock level right after it. */
    record Applied(UUID movementId, BigDecimal balanceAfter) {
    }

    Applied apply(Entry e) {
        BigDecimal balance = e.change().signum() > 0 ? add(e) : deduct(e);
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO stock_movements (id, tenant_id, warehouse_id, item_id, type, quantity_change, balance_after,
                                             work_order_id, transfer_id, purchase_order_id, note, created_at, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, e.tenantId(), e.warehouseId(), e.itemId(), e.type().name(), e.change(), balance,
                e.workOrderId(), e.transferId(), e.purchaseOrderId(), e.note(), Timestamp.from(e.at()), e.by());
        return new Applied(id, balance);
    }

    private BigDecimal add(Entry e) {
        return jdbc.queryForObject("""
                INSERT INTO stock_levels (tenant_id, warehouse_id, item_id, quantity, updated_at)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (warehouse_id, item_id)
                DO UPDATE SET quantity = stock_levels.quantity + EXCLUDED.quantity, updated_at = EXCLUDED.updated_at
                RETURNING quantity
                """, BigDecimal.class, e.tenantId(), e.warehouseId(), e.itemId(), e.change(), Timestamp.from(e.at()));
    }

    private BigDecimal deduct(Entry e) {
        BigDecimal needed = e.change().negate();
        List<BigDecimal> updated = jdbc.queryForList("""
                UPDATE stock_levels SET quantity = quantity - ?, updated_at = ?
                WHERE tenant_id = ? AND warehouse_id = ? AND item_id = ? AND quantity >= ?
                RETURNING quantity
                """, BigDecimal.class, needed, Timestamp.from(e.at()), e.tenantId(), e.warehouseId(), e.itemId(), needed);
        if (updated.isEmpty()) {
            throw new BusinessRuleViolationException("Not enough stock: " + quantity(e.tenantId(), e.warehouseId(),
                    e.itemId()).stripTrailingZeros().toPlainString() + " available, "
                    + needed.stripTrailingZeros().toPlainString() + " requested");
        }
        BigDecimal balance = updated.getFirst();
        announceIfLow(e, balance, needed);
        return balance;
    }

    /** Only when this deduction CROSSES the reorder level, so managers get one alert, not one per part used. */
    private void announceIfLow(Entry e, BigDecimal balance, BigDecimal deducted) {
        jdbc.query("""
                SELECT i.reorder_level, i.sku, i.name, w.code FROM inventory_items i
                JOIN warehouses w ON w.tenant_id = i.tenant_id AND w.id = ?
                WHERE i.tenant_id = ? AND i.id = ?
                """, rs -> {
            BigDecimal reorder = rs.getBigDecimal("reorder_level");
            if (balance.compareTo(reorder) <= 0 && balance.add(deducted).compareTo(reorder) > 0) {
                metrics.counter("opspilot.stock.low_alerts").increment();
                events.publishEvent(new LowStockEvent(e.tenantId(), e.warehouseId(), rs.getString("code"), e.itemId(),
                        rs.getString("sku"), rs.getString("name"), balance, reorder));
            }
        }, e.warehouseId(), e.tenantId(), e.itemId());
    }

    BigDecimal quantity(UUID tenantId, UUID warehouseId, UUID itemId) {
        List<BigDecimal> q = jdbc.queryForList(
                "SELECT quantity FROM stock_levels WHERE tenant_id = ? AND warehouse_id = ? AND item_id = ?",
                BigDecimal.class, tenantId, warehouseId, itemId);
        return q.isEmpty() ? BigDecimal.ZERO : q.getFirst();
    }

    boolean hasStock(UUID tenantId, UUID warehouseId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM stock_levels WHERE tenant_id = ? AND warehouse_id = ? AND quantity > 0)",
                Boolean.class, tenantId, warehouseId));
    }
}
