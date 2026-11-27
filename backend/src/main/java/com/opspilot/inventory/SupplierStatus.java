package com.opspilot.inventory;

/** INACTIVE suppliers stay for history (old purchase orders) but can't get new orders. */
public enum SupplierStatus {
    ACTIVE,
    INACTIVE
}
