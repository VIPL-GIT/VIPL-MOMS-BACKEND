package com.tattvamedha.moms.treatment.dto;

import com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse;
import com.tattvamedha.moms.treatment.dto.response.DiagnosisResponse;
import com.tattvamedha.moms.treatment.dto.response.EncounterResponse;
import com.tattvamedha.moms.treatment.dto.response.PrescriptionItemResponse;
import com.tattvamedha.moms.treatment.dto.response.PrescriptionResponse;
import com.tattvamedha.moms.treatment.dto.response.ReferralResponse;
import com.tattvamedha.moms.treatment.dto.response.TreatmentPlanResponse;
import com.tattvamedha.moms.treatment.dto.response.VitalSignResponse;
import com.tattvamedha.moms.treatment.entity.enums.AnaesthesiaType;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisType;
import com.tattvamedha.moms.treatment.entity.enums.EncounterType;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.OrderType;
import com.tattvamedha.moms.treatment.entity.enums.Route;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request/response contracts for the consultation workflow (Flow E) and theatre workflow (Flow K). */
public final class ClinicalDtos {

    private ClinicalDtos() {
    }

    public record OpenEncounterRequest(
            @NotNull(message = "Patient is required") UUID patientId,
            @NotNull(message = "Encounter type is required") EncounterType encounterType,
            UUID appointmentId,
            UUID admissionId,
            @NotNull(message = "Department is required") UUID departmentId,
            UUID doctorId,
            @Size(max = 1000) String chiefComplaint) {
    }

    public record ClinicalNotesRequest(
            @Size(max = 1000) String chiefComplaint,
            @Size(max = 8000) String historyOfPresentIllness,
            @Size(max = 8000) String examinationNotes,
            @Size(max = 8000) String clinicalNotes,
            LocalDate followUpDate,
            @Size(max = 2000) String followUpInstructions) {
    }

    public record AmendmentRequest(
            @NotBlank @Pattern(regexp = "chiefComplaint|historyOfPresentIllness|examinationNotes|clinicalNotes|followUpInstructions",
                    message = "This field cannot be amended") String fieldName,
            @NotBlank(message = "Amended text is required") @Size(max = 8000) String newText,
            @NotBlank(message = "Reason for amendment is required") @Size(max = 500) String reason) {
    }

    public record VitalSignsRequest(
            @DecimalMin(value = "25", message = "Temperature looks implausible") @DecimalMax(value = "45", message = "Temperature looks implausible") BigDecimal temperatureCelsius,
            @Min(20) @Max(300) Integer pulseRate,
            @Min(4) @Max(80) Integer respiratoryRate,
            @Min(40) @Max(300) Integer systolicBp,
            @Min(20) @Max(200) Integer diastolicBp,
            @Min(30) @Max(100) Integer spo2Percent,
            @DecimalMin("20") @DecimalMax("260") BigDecimal heightCm,
            @DecimalMin("0.3") @DecimalMax("400") BigDecimal weightKg,
            @Min(0) @Max(10) Integer painScore,
            @Min(10) @Max(1500) Integer bloodGlucoseMgDl,
            @Size(max = 500) String notes) {
    }

    public record DiagnosisRequest(
            @Pattern(regexp = "^[A-Z][0-9]{2}(\\.[0-9A-Z]{1,4})?$", message = "Enter a valid ICD-10 code (e.g. J18.9)") String icd10Code,
            @NotBlank(message = "Diagnosis description is required") @Size(max = 500) String description,
            @NotNull(message = "Diagnosis type is required") DiagnosisType diagnosisType,
            Boolean primaryDiagnosis,
            @Size(max = 1000) String notes) {
    }

    /** Correction of a diagnosis on a completed encounter; the original is kept as SUPERSEDED. */
    public record DiagnosisAmendmentRequest(
            @Pattern(regexp = "^[A-Z][0-9]{2}(\\.[0-9A-Z]{1,4})?$", message = "Enter a valid ICD-10 code (e.g. J18.9)") String icd10Code,
            @NotBlank(message = "Diagnosis description is required") @Size(max = 500) String description,
            @NotNull(message = "Diagnosis type is required") DiagnosisType diagnosisType,
            @NotBlank(message = "Reason for amendment is required") @Size(max = 500) String reason) {
    }

    public record PlaceOrderRequest(
            @NotNull(message = "Order type is required") OrderType orderType,
            @NotNull(message = "Service is required") UUID serviceId,
            @NotNull(message = "Priority is required") OrderPriority priority,
            @Size(max = 1000) String clinicalNotes,
            /* Phase 25: the admission problem the order is for (optional). */
            UUID problemId,
            /* Phase 25: order again although the same test is open or recent on this admission. */
            Boolean confirmDuplicate,
            @Size(max = 500) String duplicateReason,
            /* The ward round in which the order is placed (optional; same id is saved on the round note). */
            UUID roundSessionId) {

        public PlaceOrderRequest(OrderType orderType, UUID serviceId, OrderPriority priority, String clinicalNotes) {
            this(orderType, serviceId, priority, clinicalNotes, null, null, null, null);
        }

        public PlaceOrderRequest(OrderType orderType, UUID serviceId, OrderPriority priority, String clinicalNotes, UUID problemId,
                                 Boolean confirmDuplicate, String duplicateReason) {
            this(orderType, serviceId, priority, clinicalNotes, problemId, confirmDuplicate, duplicateReason, null);
        }
    }

    /** Phase 21: order every component of a configured diagnostic package; each becomes its own order. */
    public record PackageOrderRequest(
            @NotNull(message = "Package is required") UUID packageId,
            @NotNull(message = "Priority is required") OrderPriority priority,
            @Size(max = 1000) String clinicalNotes,
            UUID roundSessionId) {

        public PackageOrderRequest(UUID packageId, OrderPriority priority, String clinicalNotes) {
            this(packageId, priority, clinicalNotes, null);
        }
    }

    public record PackageOrderResult(UUID packageOrderId, String packageName, java.math.BigDecimal packagePrice,
                                     List<com.tattvamedha.moms.treatment.dto.response.ClinicalOrderResponse> orders,
                                     List<String> notOrderable) {
    }

    public record ReasonRequest(@NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record PrescriptionItemInput(
            @NotNull(message = "Medicine is required") UUID medicineId,
            @NotBlank(message = "Dose is required") @Size(max = 60) String dose,
            @NotNull(message = "Route is required") Route route,
            @NotBlank(message = "Frequency is required") @Size(max = 60) String frequency,
            @Min(value = 1, message = "Duration must be at least 1 day") @Max(365) Integer durationDays,
            @NotNull(message = "Quantity is required") @Min(value = 1, message = "Quantity must be at least 1") @Max(10000) Integer quantity,
            @Size(max = 500) String instructions,
            /* Phase 21 (inpatients): 24-hour clock times such as "08:00,20:00"; as-needed; IV infusion with the prescriber's rate and volume. */
            @Size(max = 200) String administrationTimes,
            java.time.Instant startAt,
            Boolean prn,
            @Size(max = 500) String prnInstructions,
            Boolean infusion,
            @Size(max = 120) String infusionRate,
            @Size(max = 120) String infusionVolume) {
    }

    public record PrescribeRequest(
            @NotEmpty(message = "Add at least one medicine") @Size(max = 50) List<@Valid PrescriptionItemInput> items,
            @Size(max = 1000) String notes,
            @Size(max = 500) String allergyOverrideReason,
            /* Phase 25: the admission problem treated (optional). */
            UUID problemId,
            /* Phase 25: prescribe although another doctor's active order has the same medicine on this admission. */
            Boolean confirmDuplicate,
            /* The ward round in which the prescription is issued (optional). */
            UUID roundSessionId) {

        public PrescribeRequest(List<PrescriptionItemInput> items, String notes, String allergyOverrideReason) {
            this(items, notes, allergyOverrideReason, null, null, null);
        }

        public PrescribeRequest(List<PrescriptionItemInput> items, String notes, String allergyOverrideReason, UUID problemId,
                                Boolean confirmDuplicate) {
            this(items, notes, allergyOverrideReason, problemId, confirmDuplicate, null);
        }
    }

    /** Delivered by laboratory / radiology services as the order progresses. */
    public record OrderStatusEvent(@NotNull UUID clinicalOrderId, @NotBlank String status, @Size(max = 1000) String resultSummary,
                                   /* The department's own step (e.g. SAMPLE_COLLECTED, SCHEDULED) and when it happened. */
                                   @Size(max = 40) String departmentStatus, java.time.Instant at) {

        public OrderStatusEvent(UUID clinicalOrderId, String status, String resultSummary) {
            this(clinicalOrderId, status, resultSummary, null, null);
        }
    }

    /** Delivered by pharmacy-service after each dispensing. */
    public record DispenseEvent(@NotNull UUID prescriptionId, @NotEmpty List<@Valid DispensedLine> lines) {
    }

    public record DispensedLine(@NotNull UUID prescriptionItemId, @NotNull @Min(0) Integer totalDispensedQuantity) {
    }

    public record PrescriptionView(PrescriptionResponse prescription, List<PrescriptionItemResponse> items) {
    }

    public record EncounterDetail(EncounterResponse encounter, List<VitalSignResponse> vitals, List<DiagnosisResponse> diagnoses,
                                  List<ClinicalOrderResponse> orders, List<PrescriptionView> prescriptions,
                                  List<TreatmentPlanResponse> plans, List<ReferralResponse> referrals) {
    }

    public record ScheduleSurgeryRequest(
            @NotNull(message = "Patient is required") UUID patientId,
            UUID encounterId,
            UUID admissionId,
            @NotNull(message = "Procedure is required") UUID procedureServiceId,
            @NotNull(message = "Surgeon is required") UUID surgeonId,
            UUID anaesthetistId,
            @NotNull(message = "Anaesthesia type is required") AnaesthesiaType anaesthesiaType,
            @NotBlank(message = "Theatre is required") @Size(max = 100) String theatreName,
            @NotNull(message = "Start time is required") Instant scheduledStart,
            @NotNull(message = "End time is required") Instant scheduledEnd) {
    }

    public record PreOpChecklistRequest(
            @NotNull Boolean consentVerified,
            @NotNull Boolean siteMarked,
            @NotNull Boolean preOpChecklistComplete) {
    }

    public record CompleteSurgeryRequest(
            @NotBlank(message = "Operative notes are required") @Size(max = 8000) String operativeNotes,
            @Size(max = 2000) String postOpInstructions) {
    }
}
