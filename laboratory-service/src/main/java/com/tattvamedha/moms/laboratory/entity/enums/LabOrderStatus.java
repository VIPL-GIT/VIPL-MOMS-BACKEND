package com.tattvamedha.moms.laboratory.entity.enums;

/** Laboratory order lifecycle. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum LabOrderStatus {
    ORDERED,
    SAMPLE_COLLECTED,
    RECEIVED,
    RESULT_ENTERED,
    VERIFIED,
    CANCELLED
}
