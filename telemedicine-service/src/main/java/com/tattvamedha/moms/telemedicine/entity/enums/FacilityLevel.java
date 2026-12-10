package com.tattvamedha.moms.telemedicine.entity.enums;

/**
 * Level of a public health facility in the telemedicine network, highest first. Stored as text; allowed values are
 * also enforced by a database CHECK constraint.
 */
public enum FacilityLevel {
    STATE_HUB(1),
    MEDICAL_COLLEGE(2),
    DISTRICT_HOSPITAL(3),
    SUB_DISTRICT_HOSPITAL(4),
    /** Community Health Centre. */
    CHC(5),
    /** Primary Health Centre. */
    PHC(6),
    /** Ayushman Arogya Mandir at sub-health-centre level (formerly Health and Wellness Centre). */
    AAM_SHC(7),
    /** Private empanelled or other facility; may sit anywhere in the network. */
    OTHER(0);

    private final int rank;

    FacilityLevel(int rank) {
        this.rank = rank;
    }

    /** 1 = top of the network. 0 = no fixed place (OTHER). */
    public int rank() {
        return rank;
    }
}
