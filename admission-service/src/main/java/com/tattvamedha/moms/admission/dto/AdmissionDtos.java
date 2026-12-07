package com.tattvamedha.moms.admission.dto;

import com.tattvamedha.moms.admission.dto.response.AdmissionResponse;
import com.tattvamedha.moms.admission.dto.response.BedOccupancyResponse;
import com.tattvamedha.moms.admission.dto.response.DoctorRoundResponse;
import com.tattvamedha.moms.admission.dto.response.NursingObservationResponse;
import com.tattvamedha.moms.admission.entity.enums.AdmissionSource;
import com.tattvamedha.moms.admission.entity.enums.AdmissionType;
import com.tattvamedha.moms.admission.entity.enums.ArrivalMode;
import com.tattvamedha.moms.admission.entity.enums.DischargeType;
import com.tattvamedha.moms.admission.entity.enums.EmergencyStatus;
import com.tattvamedha.moms.admission.entity.enums.HousekeepingStatus;
import com.tattvamedha.moms.admission.entity.enums.ObservationType;
import com.tattvamedha.moms.admission.entity.enums.TriageLevel;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class AdmissionDtos {

    private AdmissionDtos() {
    }

    public record AddWardBedRequest(@NotNull(message = "Ward is required") UUID wardId, @NotNull(message = "Bed is required") UUID bedId) {
    }

    public record HousekeepingRequest(@NotNull HousekeepingStatus status) {
    }

    /** Activate / remove a ward bed, optionally moving it to another ward. */
    public record WardBedStatusRequest(@NotNull Boolean active, UUID wardId) {
    }

    public record BedView(UUID wardBedId, UUID bedId, String bedNumber, String roomNumber, UUID wardId, String wardName,
                          HousekeepingStatus housekeepingStatus, boolean occupied, UUID admissionId, String patientName,
                          boolean allocatable, UUID roomId, String roomName, String bedType, String locationPath,
                          String location) {
    }

    /**
     * Readable location of a ward bed: Campus › Building › Floor › Wing › Ward › Room › Bed. Built from the facility
     * register copy and the ward; never stored as free text.
     */
    public static String location(com.tattvamedha.moms.admission.entity.WardBed b) {
        if (b == null) {
            return null;
        }
        java.util.List<String> parts = new java.util.ArrayList<>();
        if (b.getLocationPath() != null && !b.getLocationPath().isBlank()) {
            parts.add(b.getLocationPath());
        }
        if (b.getWard() != null) {
            parts.add(b.getWard().getName());
        }
        if (b.getRoomNumber() != null && !b.getRoomNumber().isBlank()) {
            parts.add("Room " + b.getRoomNumber() + (b.getRoomName() == null || b.getRoomName().isBlank()
                    || b.getRoomName().equalsIgnoreCase(b.getRoomNumber()) ? "" : " · " + b.getRoomName()));
        }
        parts.add("Bed " + b.getBedNumber());
        return String.join(" › ", parts);
    }

    public record AdmitRequest(
            @NotNull(message = "Patient is required") UUID patientId,
            @NotNull(message = "Admission type is required") AdmissionType admissionType,
            @NotNull(message = "Admission source is required") AdmissionSource admissionSource,
            UUID encounterId,
            UUID emergencyVisitId,
            @NotNull(message = "Admitting doctor is required") UUID admittingDoctorId,
            UUID attendingDoctorId,
            @NotNull(message = "Department is required") UUID departmentId,
            @NotNull(message = "Ward is required") UUID wardId,
            @NotNull(message = "Bed is required") UUID wardBedId,
            @NotBlank(message = "Provisional diagnosis is required") @Size(max = 500) String provisionalDiagnosis,
            @Future(message = "Expected discharge date must be in the future") LocalDate expectedDischargeDate) {
    }

    public record TransferRequest(
            @NotNull(message = "Target bed is required") UUID wardBedId,
            @NotBlank(message = "Transfer reason is required") @Size(max = 500) String reason) {
    }

    /**
     * Phase 22c: correct the details of an admitted patient. The client sends the full set of editable values; only
     * those that differ from the admission are changed and recorded. The ward, room and bed change through a transfer;
     * the patient and the admitting doctor never change (cancel the admission if it was made for the wrong patient).
     */
    public record UpdateAdmissionRequest(
            @NotNull(message = "Attending doctor is required") UUID attendingDoctorId,
            @NotNull(message = "Department is required") UUID departmentId,
            @NotNull(message = "Admission type is required") AdmissionType admissionType,
            @NotNull(message = "Admission source is required") AdmissionSource admissionSource,
            @NotBlank(message = "Provisional diagnosis is required") @Size(max = 500, message = "Provisional diagnosis must be at most 500 characters") String provisionalDiagnosis,
            LocalDate expectedDischargeDate,
            @NotBlank(message = "Reason for the change is required") @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
    }

    /** One changed field of an admission (old value -> new value), with the reason and who changed it. */
    public record AdmissionChangeResponse(UUID id, UUID changeGroup, String field, String fieldLabel, String oldValue,
                                          String newValue, String reason, UUID changedBy, String changedByName,
                                          java.time.Instant changedAt) {
    }

    public record ObservationRequest(
            @NotNull ObservationType observationType,
            @NotBlank @Size(max = 500) String summary,
            @Size(max = 4000) String details) {
    }

    /**
     * A ward round. {@code doctorId} is the doctor who saw the patient: empty for "me" (the signed-in doctor); another
     * doctor only for staff allowed to write rounds down for a doctor (the round then awaits that doctor's
     * confirmation). {@code seenAt} defaults to now.
     */
    public record RoundRequest(
            UUID doctorId,
            com.tattvamedha.moms.admission.entity.enums.RoundType roundType,
            java.time.Instant seenAt,
            com.tattvamedha.moms.admission.entity.enums.PatientCondition patientCondition,
            @Size(max = 2000, message = "Complaints must be at most 2000 characters") String complaints,
            @NotBlank(message = "Findings are required") @Size(max = 4000, message = "Findings must be at most 4000 characters") String findings,
            @Size(max = 2000, message = "Assessment must be at most 2000 characters") String assessment,
            @Size(max = 4000, message = "Plan must be at most 4000 characters") String plan,
            @Size(max = 2000, message = "Instructions must be at most 2000 characters") String nursingInstructions,
            java.time.Instant nextReviewAt,
            java.time.Instant startedAt,
            /* The id the round workspace gave this round (orders placed in it carry the same id). */
            UUID roundSessionId) {

        public RoundRequest(UUID doctorId, com.tattvamedha.moms.admission.entity.enums.RoundType roundType, java.time.Instant seenAt,
                            com.tattvamedha.moms.admission.entity.enums.PatientCondition patientCondition, String complaints, String findings,
                            String assessment, String plan, String nursingInstructions, java.time.Instant nextReviewAt, java.time.Instant startedAt) {
            this(doctorId, roundType, seenAt, patientCondition, complaints, findings, assessment, plan, nursingInstructions, nextReviewAt, startedAt, null);
        }
    }

    /** Phase 23: per admission, the last round and the latest nursing observations, for the doctor's ward-round list. */
    public record RoundOverview(UUID admissionId, java.time.Instant lastRoundAt, String lastRoundDoctorName,
                                com.tattvamedha.moms.admission.entity.enums.PatientCondition lastCondition,
                                java.time.Instant nextReviewAt, long roundsAwaitingConfirmation,
                                LatestObservation latestVitals, LatestObservation latestNote) {
    }

    public record LatestObservation(String type, String summary, java.time.Instant observedAt, String recordedByName) {
    }

    public record AdmissionIdList(@jakarta.validation.constraints.NotNull @Size(max = 200) List<UUID> admissionIds) {
    }

    public record RoundAddendumRequest(@NotBlank(message = "Write the addendum") @Size(max = 2000, message = "At most 2000 characters") String note) {
    }

    public record RoundAddendumResponse(UUID id, UUID roundId, String note, UUID addedBy, String addedByName, java.time.Instant addedAt) {
    }

    /** A round written down for the signed-in doctor that still needs their confirmation. */
    public record RoundAwaitingConfirmation(UUID roundId, UUID admissionId, String admissionNumber, String patientName,
                                            String wardName, java.time.Instant seenAt, String recordedByName) {
    }

    public record InitiateDischargeRequest(
            @NotNull(message = "Discharge type is required") DischargeType dischargeType,
            @NotBlank(message = "Final diagnosis is required") @Size(max = 1000) String finalDiagnosis,
            @NotBlank(message = "Discharge summary is required") @Size(max = 20000) String dischargeSummary,
            @Size(max = 2000) String followUpInstructions,
            LocalDate followUpDate) {
    }

    public record ClearanceRequest(@NotBlank String clearance) {
    }

    public record ReasonRequest(@NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record AdmissionDetail(AdmissionResponse admission, String currentBedNumber, List<BedOccupancyResponse> bedHistory,
                                  List<NursingObservationResponse> observations, List<DoctorRoundResponse> rounds,
                                  String currentLocation, List<AdmissionChangeResponse> changes, String departmentName,
                                  List<RoundAddendumResponse> roundAddenda, UUID viewerStaffId) {
    }

    public record RegisterEmergencyRequest(
            @NotNull(message = "Patient is required") UUID patientId,
            @NotNull(message = "Arrival mode is required") ArrivalMode arrivalMode,
            @NotBlank(message = "Chief complaint is required") @Size(max = 500) String chiefComplaint,
            Boolean medicoLegalCase,
            @Size(max = 60) String mlcNumber,
            @Size(max = 150) String policeStation) {
    }

    public record TriageRequest(
            @NotNull(message = "Triage level is required") TriageLevel triageLevel,
            @Size(max = 1000) String triageNotes,
            @Size(max = 30) String bayNumber) {
    }

    public record AssignDoctorRequest(@NotNull UUID doctorId) {
    }

    public record DispositionRequest(
            @NotNull(message = "Disposition is required") EmergencyStatus disposition,
            @Size(max = 1000) String notes) {
    }

    /** Billing-service clearance view. */
    public record BillingBalance(UUID admissionId, BigDecimal unbilledAmount, BigDecimal invoicedAmount, BigDecimal paidAmount,
                                 BigDecimal balanceDue, BigDecimal availableDeposit, boolean cleared) {
    }

    /** Physical bed master from hospital-service. */
    public record BedReference(UUID bedId, String bedNumber, String bedType, String masterStatus, String chargeCategory,
                               boolean active, UUID roomId, String roomNumber, String roomName, String roomType,
                               UUID departmentId, UUID floorId, String floorName, UUID hospitalId,
                               String campusName, String buildingName, String wingName, UUID wingId) {

        /** Campus › Building › Floor › Wing (the room's parents in the facility register). */
        public String locationPath() {
            java.util.List<String> parts = new java.util.ArrayList<>();
            for (String p : new String[] {campusName, buildingName, floorName, wingName}) {
                if (p != null && !p.isBlank()) {
                    parts.add(p);
                }
            }
            return parts.isEmpty() ? null : String.join(" › ", parts);
        }
    }
}
