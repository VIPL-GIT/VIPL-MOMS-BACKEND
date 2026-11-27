package com.tattvamedha.moms.treatment.entity.enums;

/** Anaesthesia. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AnaesthesiaType {
    GENERAL,
    SPINAL,
    EPIDURAL,
    REGIONAL,
    LOCAL,
    SEDATION,
    NONE
}
