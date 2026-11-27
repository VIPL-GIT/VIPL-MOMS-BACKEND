package com.tattvamedha.moms.inventory.entity.enums;

/** Maintenance activity. Stored as text; allowed values are also enforced by a database CHECK constraint. */
public enum MaintenanceType {
    PREVENTIVE,
    BREAKDOWN,
    CALIBRATION,
    AMC_VISIT,
    INSTALLATION
}
