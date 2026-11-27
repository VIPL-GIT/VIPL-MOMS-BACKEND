package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.AnaesthesiaType;
import com.tattvamedha.moms.treatment.entity.enums.SurgeryStatus;

/** API representation of Surgery booking. */
public record SurgeryBookingResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String surgeryNumber,
        UUID patientId,
        String patientName,
        String patientUhid,
        UUID encounterId,
        UUID admissionId,
        UUID procedureServiceId,
        String procedureName,
        UUID surgeonId,
        String surgeonName,
        UUID anaesthetistId,
        AnaesthesiaType anaesthesiaType,
        String theatreName,
        Instant scheduledStart,
        Instant scheduledEnd,
        SurgeryStatus status,
        boolean consentVerified,
        boolean siteMarked,
        boolean preOpChecklistComplete,
        Instant actualStart,
        Instant actualEnd,
        String operativeNotes,
        String postOpInstructions,
        String cancellationReason,
        boolean chargePosted,
        Instant createdAt,
        Instant updatedAt,
        long version) {
}
