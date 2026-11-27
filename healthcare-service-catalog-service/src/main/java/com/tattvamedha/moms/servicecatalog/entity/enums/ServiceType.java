package com.tattvamedha.moms.servicecatalog.entity.enums;

/** Kind of billable healthcare service. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum ServiceType {
    CONSULTATION,
    PROCEDURE,
    LAB_TEST,
    IMAGING,
    BED_CHARGE,
    NURSING,
    SURGERY,
    THERAPY,
    EMERGENCY,
    PACKAGE,
    OTHER
}
