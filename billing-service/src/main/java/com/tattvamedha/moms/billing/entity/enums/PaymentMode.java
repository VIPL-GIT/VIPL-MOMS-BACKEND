package com.tattvamedha.moms.billing.entity.enums;

/** Payment instrument. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum PaymentMode {
    CASH,
    CARD,
    UPI,
    NET_BANKING,
    CHEQUE,
    INSURANCE,
    DEPOSIT
}
