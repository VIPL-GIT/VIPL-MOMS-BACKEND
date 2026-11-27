package com.tattvamedha.moms.pharmacy.entity.enums;

/** Stock movement. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum StockTxnType {
    RECEIPT,
    DISPENSE,
    RETURN,
    ADJUSTMENT_IN,
    ADJUSTMENT_OUT,
    EXPIRY_WRITE_OFF,
    TRANSFER_OUT,
    TRANSFER_IN
}
