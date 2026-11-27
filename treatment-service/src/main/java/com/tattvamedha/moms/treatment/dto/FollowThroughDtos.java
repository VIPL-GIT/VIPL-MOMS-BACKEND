package com.tattvamedha.moms.treatment.dto;

import com.tattvamedha.moms.treatment.entity.enums.AdministrationOutcome;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Requests and views for referrals being answered, medicines being stopped and the inpatient medication chart. */
public final class FollowThroughDtos {

    private FollowThroughDtos() {
    }

    public record ReferralResponseRequest(@Size(max = 1000) String note) {
    }

    public record CompleteReferralRequest(UUID seenEncounterId, @Size(max = 1000) String note) {
    }

    public record RecordAdministrationRequest(
            @NotNull(message = "Choose what happened with this dose") AdministrationOutcome outcome,
            Instant administeredAt,
            @Size(max = 120) String doseGiven,
            @Size(max = 40) String route,
            @Size(max = 500) String reason,
            @Size(max = 1000) String notes,
            UUID admissionId,
            Boolean confirmRepeatDose) {
    }

    public record EnteredInErrorRequest(@NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record AdministrationView(UUID id, UUID prescriptionItemId, AdministrationOutcome outcome, Instant administeredAt,
                                     String doseGiven, String route, String reason, String notes, String administeredByName,
                                     Instant enteredInErrorAt, String enteredInErrorReason, UUID doseTaskId, String identification) {
    }

    public record ChartItem(UUID prescriptionItemId, UUID prescriptionId, String prescriptionNumber, UUID encounterId,
                            String prescribedBy, Instant prescribedAt, String medicineName, String strength, String dosageForm,
                            String dose, String route, String frequency, Integer durationDays, String instructions,
                            boolean active, Instant discontinuedAt, String discontinueReason, Instant lastGivenAt,
                            List<AdministrationView> administrations,
                            String administrationTimes, Instant startAt, Instant stopAt, boolean prn, String prnInstructions,
                            boolean infusion, String infusionRate, String infusionVolume, Instant heldAt, String holdReason) {
    }

    public record MedicationChart(UUID admissionId, UUID patientId, List<ChartItem> items) {
    }
}
