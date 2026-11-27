package com.tattvamedha.moms.treatment.entity.enums;

/** What happened when a dose was due. Anything but GIVEN needs a reason. */
public enum AdministrationOutcome {
    GIVEN,
    HELD,
    REFUSED,
    MISSED
}
