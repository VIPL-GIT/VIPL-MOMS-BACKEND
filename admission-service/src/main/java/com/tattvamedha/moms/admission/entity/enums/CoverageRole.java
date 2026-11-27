package com.tattvamedha.moms.admission.entity.enums;

/** What a nurse does during a coverage period. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum CoverageRole {
    /** Cares for the patients of the named wards. */
    WARD_NURSE,
    /** Ward in-charge: the named wards (or the hospital), with supervisory views when permitted. */
    SENIOR_NURSE,
    /** Nursing supervisor: named wards or the whole hospital, with supervisory views when permitted. */
    SUPERVISOR
}
