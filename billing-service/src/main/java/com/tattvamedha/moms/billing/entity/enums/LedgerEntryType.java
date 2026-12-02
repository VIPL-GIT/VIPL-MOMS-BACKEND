package com.tattvamedha.moms.billing.entity.enums;

/** Ledger entry. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum LedgerEntryType {
    CHARGE,
    CHARGE_REVERSAL,
    INVOICE_ISSUED,
    INVOICE_CANCELLED,
    DISCOUNT,
    PAYMENT,
    PAYMENT_REVERSAL,
    REFUND,
    DEPOSIT_RECEIVED,
    DEPOSIT_APPLIED,
    DEPOSIT_REFUNDED,
    PAYER_SETTLEMENT,
    PAYER_SHORTFALL
}
