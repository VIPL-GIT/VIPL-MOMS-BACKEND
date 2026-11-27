package com.tattvamedha.moms.administration.dto.response;

import com.tattvamedha.moms.administration.entity.enums.StaffType;
import java.util.UUID;

/**
 * The few public facts about an active colleague that clinical screens need to pick a person (admitting doctor,
 * attending doctor, doctor filter). No contact, personal or employment details.
 */
public record StaffDirectoryEntry(UUID id, String displayName, StaffType staffType, String designation,
                                  UUID primaryDepartmentId, String primaryDepartmentName, UUID photoFileId) {

    public static StaffDirectoryEntry of(StaffResponse s) {
        return new StaffDirectoryEntry(s.id(), s.displayName(), s.staffType(), s.designation(),
                s.primaryDepartmentId(), s.primaryDepartmentName(), s.photoFileId());
    }
}
