package com.tattvamedha.moms.integration.entity.enums;

/** External system type. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum SystemType {
    PACS,
    LIS,
    ABDM_GATEWAY,
    SMS_PROVIDER,
    EMAIL_PROVIDER,
    PAYMENT_GATEWAY,
    TPA,
    ERP,
    OTHER
}
