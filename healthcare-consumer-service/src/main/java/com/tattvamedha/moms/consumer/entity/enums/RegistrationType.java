package com.tattvamedha.moms.consumer.entity.enums;

/** Channel of hospital registration. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum RegistrationType {
    WALK_IN,
    OPD,
    EMERGENCY,
    IPD,
    ONLINE,
    REFERRAL
}
