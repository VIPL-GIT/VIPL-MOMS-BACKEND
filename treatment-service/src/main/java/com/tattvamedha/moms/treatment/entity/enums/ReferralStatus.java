package com.tattvamedha.moms.treatment.entity.enums;

/** Referral lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ReferralStatus {
    OPEN,
    ACCEPTED,
    COMPLETED,
    DECLINED,
    CANCELLED
}
