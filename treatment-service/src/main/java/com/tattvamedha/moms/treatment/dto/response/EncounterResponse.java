package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.EncounterStatus;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;

/** API representation of Encounter. */
public record EncounterResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String encounterNumber,
        UUID patientId,
        String patientName,
        String patientUhid,
        String patientMrn,
        String patientGender,
        LocalDate patientDateOfBirth,
        EncounterType encounterType,
        EncounterStatus status,
        UUID appointmentId,
        UUID admissionId,
        UUID departmentId,
        String departmentName,
        UUID doctorId,
        String doctorName,
        Instant startedAt,
        Instant completedAt,
        String chiefComplaint,
        String historyOfPresentIllness,
        String examinationNotes,
        String clinicalNotes,
        LocalDate followUpDate,
        String followUpInstructions,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
