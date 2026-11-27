package com.opspilot.inventory;

/**
 * DRAFT (editable) -> ORDERED (sent to the supplier, lines frozen) -> PARTIALLY_RECEIVED -> RECEIVED.
 * DRAFT or ORDERED with nothing received can be CANCELLED. Once goods arrived the PO can't be cancelled: the stock
 * is real, so a mistake is fixed with a stock adjustment instead.
 */
public enum PurchaseOrderStatus {
    DRAFT,
    ORDERED,
    PARTIALLY_RECEIVED,
    RECEIVED,
    CANCELLED;

    public boolean isOpen() {
        return this == ORDERED || this == PARTIALLY_RECEIVED;
    }
}
