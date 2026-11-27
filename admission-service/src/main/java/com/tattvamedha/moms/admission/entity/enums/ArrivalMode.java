package com.tattvamedha.moms.admission.entity.enums;

/** ER arrival mode. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ArrivalMode {
    WALK_IN,
    AMBULANCE,
    POLICE,
    REFERRAL,
    OTHER
}
