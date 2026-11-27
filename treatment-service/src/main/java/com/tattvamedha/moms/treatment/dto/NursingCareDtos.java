package com.tattvamedha.moms.treatment.dto;

import com.tattvamedha.moms.treatment.entity.enums.AdministrationOutcome;
import com.tattvamedha.moms.treatment.entity.enums.DoseTaskStatus;
import com.tattvamedha.moms.treatment.entity.enums.InfusionEventType;
import com.tattvamedha.moms.treatment.entity.enums.InfusionStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Ward nursing queue: scheduled doses, infusions and what needs attention, built from the doctor's active orders. */
public final class NursingCareDtos {
    private NursingCareDtos() {
    }

    /** How the nurse identified the patient before acting: wristband scan, or manual with a reason. */
    public record Identification(
            @NotNull(message = "Confirm how the patient was identified") @Pattern(regexp = "SCAN|MANUAL", message = "Identification must be SCAN or MANUAL") String method,
            @Size(max = 500) String manualReason) {
    }

    /**
     * Outcome of one scheduled dose. {@code expectedVersion} is the task version the nurse saw; {@code idempotencyKey}
     * makes a retried request return the same result instead of a second chart entry.
     */
    public record RecordDoseRequest(
            @NotNull(message = "Choose the outcome") AdministrationOutcome outcome,
            @Size(max = 60) String doseGiven,
            @Size(max = 40) String route,
            @Size(max = 500) String reason,
            @Size(max = 1000) String notes,
            Long expectedVersion,
            @Size(max = 80) String idempotencyKey,
            @NotNull(message = "Confirm how the patient was identified") Identification identification) {
    }

    public record HoldRequest(@Size(max = 500) String reason) {
    }

    public record StartInfusionRequest(
            @Size(max = 120) String rateObserved,
            @Size(max = 200) String siteCondition,
            @Size(max = 1000) String note,
            @Size(max = 80) String idempotencyKey,
            @NotNull(message = "Confirm how the patient was identified") Identification identification) {
    }

    public record InfusionEventRequest(
            @NotNull(message = "Choose the event") InfusionEventType eventType,
            @Size(max = 120) String rateObserved,
            @Size(max = 120) String volumeInfused,
            @Size(max = 200) String siteCondition,
            @Size(max = 1000) String note,
            @Size(max = 80) String idempotencyKey,
            Long expectedVersion) {
    }

    public record DoseTaskView(UUID id, long version, UUID admissionId, UUID patientId, UUID prescriptionItemId, UUID prescriptionId,
                               String medicineName, String strength, String dosageForm, String dose, String route, String frequency,
                               String instructions, Instant dueAt, DoseTaskStatus status, String bucket,
                               String claimedByName, Instant claimedAt, String completedByName, Instant completedAt,
                               UUID administrationId, String cancelReason) {
    }

    public record InfusionEventView(UUID id, InfusionEventType eventType, Instant eventAt, String recordedByName,
                                    String rateObserved, String volumeInfused, String siteCondition, String note) {
    }

    public record InfusionView(UUID id, long version, UUID admissionId, UUID prescriptionItemId, String medicineName, String orderedRate,
                               String orderedVolume, InfusionStatus status, Instant startedAt, String startedByName,
                               Instant endedAt, String endedByName, String endReason, boolean orderActive,
                               Instant lastCheckAt, List<InfusionEventView> events) {
    }

    /** An infusion order that has not been started yet, or a line that cannot be scheduled. */
    public record OrderLine(UUID prescriptionItemId, UUID prescriptionId, String medicineName, String dose, String route,
                            String frequency, String instructions, String infusionRate, String infusionVolume,
                            boolean prn, String prnInstructions, String attention) {
    }

    public record PatientCare(UUID admissionId, String admissionNumber, UUID patientId, String patientName, String patientUhid,
                              UUID wardId, String wardName, String roomNumber, String bedNumber, String attendingDoctorName,
                              boolean wristbandActive, List<DoseTaskView> doses, List<InfusionView> infusions,
                              List<OrderLine> infusionOrders, List<OrderLine> asNeeded, List<OrderLine> attention) {
    }

    public record Buckets(long dueNow, long upcoming, long inProgress, long completed, long held, long overdue, long attention,
                          long activeInfusions) {
    }

    public record Worklist(Instant at, boolean onDuty, List<WardOption> wards, Buckets counts, List<PatientCare> patients) {
    }

    public record WardOption(UUID id, String name) {
    }

    /** One admission's care record for the doctor and the medication chart. */
    public record AdmissionCare(UUID admissionId, List<DoseTaskView> doses, List<InfusionView> infusions) {
    }

    /** Internal (admission-service): counts per admission for the staffing overview. */
    public record TaskCounts(long dueNow, long overdue, long upcoming, long activeInfusions) {
    }

    public record AdmissionIds(@NotNull @Size(max = 2000) List<UUID> admissionIds) {
    }

    public record OpenCare(long runningInfusions, long openDoses) {
    }

    public record CountsResponse(Map<UUID, TaskCounts> counts) {
    }
}
