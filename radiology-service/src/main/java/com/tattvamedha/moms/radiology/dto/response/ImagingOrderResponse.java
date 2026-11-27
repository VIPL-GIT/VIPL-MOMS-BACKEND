package com.tattvamedha.moms.radiology.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.radiology.entity.enums.ImagingStatus;
import com.tattvamedha.moms.radiology.entity.enums.Priority;

/** API representation of Imaging order. */
public record ImagingOrderResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID clinicalOrderId,
        String clinicalOrderNumber,
        UUID encounterId,
        UUID patientId,
        String patientName,
        String patientUhid,
        UUID serviceId,
        String serviceName,
        UUID examinationId,
        Priority priority,
        ImagingStatus status,
        String clinicalNotes,
        String orderingDoctorName,
        Instant orderedAt,
        Instant scheduledAt,
        String roomName,
        Instant performedAt,
        UUID performedBy,
        String accessionNumber,
        String studyInstanceUid,
        String pacsUrl,
        String findings,
        String impression,
        Instant reportedAt,
        UUID reportedBy,
        Instant verifiedAt,
        UUID verifiedBy,
        String verifierName,
        String cancellationReason,
        Instant createdAt,
        Instant updatedAt,
        long version,
        String technicianNotes,
        String performerName,
        String reporterName,
        Instant amendedAt,
        Instant startedAt,
        String starterName,
        com.tattvamedha.moms.radiology.entity.enums.Modality modality) {

    /** The same order without the report text (for anyone outside radiology before the report is released). */
    public ImagingOrderResponse withoutReport() {
        return new ImagingOrderResponse(id, tenantId, hospitalId, clinicalOrderId, clinicalOrderNumber, encounterId, patientId,
                patientName, patientUhid, serviceId, serviceName, examinationId, priority, status, clinicalNotes, orderingDoctorName,
                orderedAt, scheduledAt, roomName, performedAt, performedBy, accessionNumber, studyInstanceUid, pacsUrl, null, null,
                null, null, null, null, null, cancellationReason, createdAt, updatedAt, version, technicianNotes, performerName,
                null, null, startedAt, starterName, modality);
    }
}
