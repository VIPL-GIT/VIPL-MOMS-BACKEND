package com.tattvamedha.moms.treatment.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Phase 23: what the doctor sees for each medicine of an admission. The three statuses are kept apart on purpose:
 * an order can be active and dispensed and still not given. "Given" appears only when a nurse recorded it.
 */
public final class MedicationStatusDtos {

    private MedicationStatusDtos() {
    }

    /** The last thing a nurse recorded for this medicine (outcome, when, who, why). */
    public record LastEvent(String outcome, Instant at, String byName, String reason) {
    }

    public record NursingStatus(long given, long held, long refused, long missed, long cancelled, long dueNow, long overdue,
                                Instant nextDueAt, LastEvent last, String infusionStatus, Instant infusionStartedAt) {
    }

    public record MedicationLine(UUID itemId, UUID prescriptionId, String prescriptionNumber, UUID encounterId,
                                 String medicineName, String strength, String dosageForm, String dose, String route, String frequency,
                                 String administrationTimes, boolean prn, String prnInstructions, boolean infusion, String infusionRate,
                                 String infusionVolume, Instant startAt, Instant stopAt, Integer durationDays, String instructions,
                                 UUID prescriberId, String prescriberName, Instant signedAt,
                                 /* ACTIVE, ON_HOLD, DISCONTINUED, COMPLETED, CANCELLED */ String orderStatus, String orderStatusReason,
                                 boolean timesMissing,
                                 /* PENDING, PARTIALLY_DISPENSED, DISPENSED, CANCELLED, NOT_APPLICABLE */ String pharmacyStatus,
                                 Integer quantity, Integer dispensedQuantity,
                                 NursingStatus nursing,
                                 /* Phase 25: the prescriber's department (encounter) and the problem treated. */
                                 String prescriberDepartment, UUID problemId,
                                 /* Phase 25: the same medicine is also active from another prescriber on this admission. */
                                 boolean alsoActiveFromAnotherPrescriber) {

        public MedicationLine withAlsoActive(boolean also) {
            return new MedicationLine(itemId, prescriptionId, prescriptionNumber, encounterId, medicineName, strength, dosageForm, dose,
                    route, frequency, administrationTimes, prn, prnInstructions, infusion, infusionRate, infusionVolume, startAt, stopAt,
                    durationDays, instructions, prescriberId, prescriberName, signedAt, orderStatus, orderStatusReason, timesMissing,
                    pharmacyStatus, quantity, dispensedQuantity, nursing, prescriberDepartment, problemId, also);
        }
    }

    public record MedicationStatus(UUID admissionId, Instant generatedAt, List<MedicationLine> lines) {
    }

    /** One admission in the doctor's ward-round list. "Today" = the last 24 hours. */
    public record AdmissionOverview(UUID admissionId, long activeMedicines, long onHold, long dueNow, long overdue,
                                    long givenToday, long heldToday, long refusedToday, long missedToday, long runningInfusions,
                                    long pendingInvestigations, long resultsReady) {
    }

    public record OverviewRequest(@jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(max = 200)
                                  List<AdmissionRef> admissions) {
    }

    public record AdmissionRef(@jakarta.validation.constraints.NotNull UUID admissionId, UUID encounterId) {
    }
}
