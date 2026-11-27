package com.tattvamedha.moms.audit.entity.enums;

/** Audit category. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum AuditCategory {
    SECURITY,
    DATA_CHANGE,
    CLINICAL_ACCESS,
    CLINICAL_ACTION,
    FINANCIAL,
    EXPORT,
    SYSTEM
}
