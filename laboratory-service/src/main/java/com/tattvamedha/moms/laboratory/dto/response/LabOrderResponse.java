package com.tattvamedha.moms.laboratory.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.laboratory.entity.enums.LabOrderStatus;
import com.tattvamedha.moms.laboratory.entity.enums.Priority;

/** API representation of Lab order. */
public record LabOrderResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID clinicalOrderId,
        String clinicalOrderNumber,
        UUID encounterId,
        UUID patientId,
        String patientName,
        String patientUhid,
        String patientGender,
        LocalDate patientDateOfBirth,
        UUID serviceId,
        String serviceCode,
        String serviceName,
        UUID testDefinitionId,
        Priority priority,
        LabOrderStatus status,
        String clinicalNotes,
        UUID orderingDoctorId,
        String orderingDoctorName,
        Instant orderedAt,
        String specimenNumber,
        Instant collectedAt,
        UUID collectedBy,
        Instant receivedAt,
        Instant resultEnteredAt,
        UUID resultEnteredBy,
        Instant verifiedAt,
        UUID verifiedBy,
        String verifierName,
        Integer rejectionCount,
        String lastRejectionReason,
        String cancellationReason,
        boolean criticalResult,
        Instant createdAt,
        Instant updatedAt,
        long version,
        /** Laboratory section of the test (pathology, haematology...), for report categories. */
        com.tattvamedha.moms.laboratory.entity.enums.LabSection section) {
}
