package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.admission.entity.enums.ArrivalMode;
import com.tattvamedha.moms.admission.entity.enums.EmergencyStatus;
import com.tattvamedha.moms.admission.entity.enums.TriageLevel;

/** API representation of Emergency visit. */
public record EmergencyVisitResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String erNumber,
        UUID patientId,
        String patientName,
        String patientUhid,
        Instant arrivalAt,
        ArrivalMode arrivalMode,
        String chiefComplaint,
        TriageLevel triageLevel,
        String triageNotes,
        Instant triagedAt,
        UUID triagedBy,
        UUID assignedDoctorId,
        String assignedDoctorName,
        String bayNumber,
        EmergencyStatus status,
        boolean medicoLegalCase,
        String mlcNumber,
        String policeStation,
        UUID encounterId,
        UUID admissionId,
        Instant dispositionAt,
        String dispositionNotes,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
