package com.tattvamedha.moms.admission.entity.enums;

/** Discharge disposition. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum DischargeType {
    ROUTINE,
    LAMA,
    DAMA,
    REFERRED,
    DEATH,
    ABSCONDED
}
