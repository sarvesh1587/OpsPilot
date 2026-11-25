package com.opspilot.inventory;

/** Sign of quantity_change: + RECEIPT, TRANSFER_IN, RETURN_FROM_WORK_ORDER; - TRANSFER_OUT, ISSUE_TO_WORK_ORDER; +/- ADJUSTMENT. */
public enum MovementType {
    RECEIPT,
    ADJUSTMENT,
    TRANSFER_OUT,
    TRANSFER_IN,
    ISSUE_TO_WORK_ORDER,
    RETURN_FROM_WORK_ORDER
}
