package com.tattvamedha.moms.treatment.dto;

import com.tattvamedha.moms.treatment.entity.enums.ProcedureStudyStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.UUID;

/** Procedure fulfilment (ECG first): perform → interpret → verify and release. */
public final class ProcedureDtos {

    private ProcedureDtos() {
    }

    public record PerformRequest(@Size(max = 2000) String notes) {
    }

    public record ReportRequest(
            @NotBlank(message = "Write the findings") @Size(max = 4000) String findings,
            @NotBlank(message = "Write the interpretation") @Size(max = 2000) String interpretation) {
    }

    public record AttachmentRequest(@NotNull(message = "Choose the file to attach") UUID fileId) {
    }

    /** Findings and interpretation are present only for people who may read them (released, or report writers). */
    public record ProcedureStudyView(UUID id, UUID clinicalOrderId, String orderNumber, UUID encounterId, UUID admissionId,
                                     UUID patientId, String patientName, String patientUhid, UUID serviceId, String serviceCode,
                                     String serviceName, String priority, String clinicalNotes, String orderingDoctorName,
                                     Instant orderedAt, ProcedureStudyStatus status, Instant performedAt, String performedByName,
                                     String performedNotes, String findings, String interpretation, Instant reportedAt,
                                     String reportedByName, UUID reportedBy, Instant verifiedAt, String verifiedByName, Instant cancelledAt,
                                     String cancelReason, long version) {

        public ProcedureStudyView withoutReport() {
            return new ProcedureStudyView(id, clinicalOrderId, orderNumber, encounterId, admissionId, patientId, patientName,
                    patientUhid, serviceId, serviceCode, serviceName, priority, clinicalNotes, orderingDoctorName, orderedAt,
                    status, performedAt, performedByName, performedNotes, null, null, reportedAt, reportedByName, reportedBy, verifiedAt,
                    verifiedByName, cancelledAt, cancelReason, version);
        }
    }

    public record Counts(long ordered, long performed, long reported) {
    }
}
