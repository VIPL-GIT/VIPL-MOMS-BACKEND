package com.tattvamedha.moms.admission.dto;

import com.tattvamedha.moms.admission.entity.enums.CoverageRole;
import com.tattvamedha.moms.admission.entity.enums.CoverageType;
import com.tattvamedha.moms.admission.entity.enums.HandoverStatus;
import com.tattvamedha.moms.admission.entity.enums.WristbandStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Requests and views of ward-based nursing: roster, coverage, wristbands, scanning and handover. */
public final class NursingDtos {
    private NursingDtos() {
    }

    // ------------------------------------------------------------------ roster

    /**
     * One coverage period, optionally repeated on the following days ({@code repeatDays}) for a rotation. Times are
     * whatever the hospital uses for that shift; nothing is assumed.
     */
    public record CoverageRequest(
            @NotNull(message = "Choose the nurse") UUID staffId,
            @NotNull(message = "Choose the coverage role") CoverageRole coverageRole,
            CoverageType coverageType,
            Boolean hospitalWide,
            @Size(max = 30, message = "At most 30 wards per coverage") List<UUID> wardIds,
            @NotBlank(message = "Shift name is required") @Size(max = 80) String shiftName,
            @NotNull(message = "Start time is required") Instant startsAt,
            @NotNull(message = "End time is required") Instant endsAt,
            @Min(value = 1, message = "Repeat for at least 1 day") @Max(value = 31, message = "Repeat for at most 31 days") Integer repeatDays,
            UUID substitutesForStaffId,
            UUID supervisorStaffId,
            @Size(max = 500) String notes) {
    }

    public record CancelRequest(@NotBlank(message = "Give a reason") @Size(max = 500) String reason) {
    }

    public record CoverageView(UUID id, UUID staffId, String staffName, CoverageRole coverageRole, CoverageType coverageType,
                               boolean hospitalWide, List<WardRef> wards, String shiftName, Instant startsAt, Instant endsAt,
                               String substitutesForName, String supervisorName, String notes, String state,
                               Instant cancelledAt, String cancelReason) {
    }

    public record WardRef(UUID id, String name) {
    }

    /** What the signed-in nurse covers now and next. */
    public record MyCoverage(boolean onDuty, boolean hospitalWide, List<WardRef> wards, List<CoverageView> current,
                             List<CoverageView> upcoming) {
    }

    // ------------------------------------------------------------------ worklist and staffing

    /** One inpatient as the ward worklist shows it. */
    public record WardPatient(UUID admissionId, String admissionNumber, UUID patientId, String patientName, String patientUhid,
                              UUID encounterId, UUID wardId, String wardName, String roomNumber, String bedNumber,
                              String status, String attendingDoctorName, Instant admittedAt, boolean wristbandActive) {
    }

    public record OnDuty(UUID staffId, String staffName, CoverageRole coverageRole, String shiftName, Instant until,
                         boolean hospitalWide) {
    }

    public record WardStaffing(UUID wardId, String wardName, int inpatients, List<OnDuty> onDuty, String coverageStatus,
                               long handoversAwaitingAcknowledgement, Instant lastHandoverAt, TaskCounts tasks) {
    }

    public record TaskCounts(long dueNow, long overdue, long upcoming, long activeInfusions) {
    }

    public record StaffingOverview(Instant at, List<WardStaffing> wards, List<OnDuty> hospitalWideSupervisors,
                                   List<String> warnings) {
    }

    // ------------------------------------------------------------------ wristbands

    public record WristbandRequest(@Size(max = 500) String reason) {
    }

    public record WristbandView(UUID id, UUID admissionId, String code, WristbandStatus status, Instant issuedAt,
                                String issuedByName, int printCount, Instant lastPrintedAt, Instant endedAt, String endReason,
                                String patientName, String patientUhid, String admissionNumber, String hospitalName,
                                String wardName, String roomNumber, String bedNumber, String gender, LocalDate dateOfBirth) {
    }

    /** {@code code}: the scanned payload. Without a code, {@code admissionId} and a reason record a manual identification. */
    public record ScanRequest(@Size(max = 120) String code, UUID admissionId, @Size(max = 500) String manualReason) {
    }

    public record ScanResult(UUID admissionId, String admissionNumber, UUID patientId, String patientName, String patientUhid,
                             String gender, LocalDate dateOfBirth, UUID encounterId, UUID wardId, String wardName,
                             String roomNumber, String bedNumber, String status, boolean manual, boolean canRecordCare) {
    }

    // ------------------------------------------------------------------ handover

    public record HandoverNoteRequest(@NotNull UUID admissionId, @NotBlank @Size(max = 2000) String note) {
    }

    public record HandoverRequest(
            @NotNull(message = "Choose the ward") UUID wardId,
            @Size(max = 80) String shiftName,
            @Size(max = 4000) String summary,
            @Valid @Size(max = 200) List<HandoverNoteRequest> notes) {
    }

    public record AcknowledgeRequest(@Size(max = 1000) String note) {
    }

    public record HandoverNoteView(UUID admissionId, String patientName, String patientUhid, String bedNumber, String note) {
    }

    public record HandoverView(UUID id, UUID wardId, String wardName, String shiftName, UUID handedOverBy, String handedOverByName,
                               Instant handedOverAt, String summary, int patientsCount, HandoverStatus status,
                               String acknowledgedByName, Instant acknowledgedAt, String acknowledgementNote,
                               List<HandoverNoteView> notes) {
    }

    // ------------------------------------------------------------------ internal (treatment-service)

    /** Whether a staff member may act on an admission now, and where the patient is. */
    public record AccessDecision(UUID admissionId, UUID patientId, UUID encounterId, UUID wardId, String wardName, String bedNumber,
                                 String admissionStatus, boolean active, boolean covered) {
    }
}
