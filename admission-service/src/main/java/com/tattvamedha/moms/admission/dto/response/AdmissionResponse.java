package com.tattvamedha.moms.admission.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.admission.entity.enums.AdmissionSource;
import com.tattvamedha.moms.admission.entity.enums.AdmissionStatus;
import com.tattvamedha.moms.admission.entity.enums.AdmissionType;
import com.tattvamedha.moms.admission.entity.enums.DischargeType;

/** API representation of Admission. */
public record AdmissionResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String admissionNumber,
        UUID patientId,
        String patientName,
        String patientUhid,
        String patientMrn,
        AdmissionType admissionType,
        AdmissionSource admissionSource,
        UUID encounterId,
        UUID emergencyVisitId,
        UUID admittingDoctorId,
        String admittingDoctorName,
        UUID attendingDoctorId,
        String attendingDoctorName,
        UUID departmentId,
        UUID wardId,
        UUID currentBedId,
        Instant admittedAt,
        LocalDate expectedDischargeDate,
        String provisionalDiagnosis,
        AdmissionStatus status,
        DischargeType dischargeType,
        Instant dischargeInitiatedAt,
        Instant dischargedAt,
        String finalDiagnosis,
        String dischargeSummary,
        String followUpInstructions,
        LocalDate followUpDate,
        boolean nursingClearance,
        boolean pharmacyClearance,
        boolean billingClearance,
        LocalDate lastBedChargeDate,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        String wardName,
        String currentBedNumber,
        String currentRoomNumber,
        String currentBedType,
        String currentLocation) {
}
