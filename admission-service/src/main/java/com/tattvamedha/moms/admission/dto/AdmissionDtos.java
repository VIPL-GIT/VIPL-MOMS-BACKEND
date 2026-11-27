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

    public record ObservationRequest(
            @NotNull ObservationType observationType,
            @NotBlank @Size(max = 500) String summary,
            @Size(max = 4000) String details) {
    }

    public record RoundRequest(@NotBlank @Size(max = 4000) String findings, @Size(max = 4000) String plan) {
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
                                  String currentLocation) {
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
                               String campusName, String buildingName, String wingName) {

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
