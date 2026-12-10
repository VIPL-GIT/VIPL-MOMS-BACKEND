package com.tattvamedha.moms.telemedicine.dto;

import com.tattvamedha.moms.telemedicine.entity.TeleReferral;
import com.tattvamedha.moms.telemedicine.entity.TeleReferralEvent;
import com.tattvamedha.moms.telemedicine.entity.TeleRosterEntry;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.FacilityLevel;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralMode;
import com.tattvamedha.moms.telemedicine.entity.enums.ReferralPriority;
import com.tattvamedha.moms.telemedicine.entity.enums.Specialty;
import com.tattvamedha.moms.telemedicine.entity.enums.TeleReferralStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Requests and responses of spoke-to-hub referrals and hub rosters. */
public final class ReferralDtos {

    private ReferralDtos() {
    }

    // ------------------------------------------------------------------ referrals

    public record CreateReferralRequest(@NotNull(message = "Choose the patient") UUID patientId,
                                        @NotNull(message = "Choose the hub") UUID toHospitalId,
                                        @NotNull(message = "Choose the specialty") Specialty specialty,
                                        @NotNull(message = "Choose the priority") ReferralPriority priority,
                                        @NotNull(message = "Choose live video or written advice") ReferralMode mode,
                                        @NotNull(message = "Record how the patient consented") ConsentMode consentMode,
                                        UUID spokeEncounterId,
                                        @NotBlank(message = "Give the chief complaint") @Size(max = 500) String chiefComplaint,
                                        @Size(max = 4000) String history,
                                        @Size(max = 1000) String vitals,
                                        @Size(max = 500) String provisionalDiagnosis,
                                        @Size(max = 1000) String question,
                                        com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage,
                                        com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus pmjayStatus,
                                        @Size(max = 30) @jakarta.validation.constraints.Pattern(regexp = "^[A-Za-z0-9-]*$",
                                                message = "PM-JAY ID may contain letters, digits and - only") String pmjayBeneficiaryId) {
    }

    /** PM-JAY cover as checked by staff (beneficiary identification system or Ayushman card). */
    public record PmjayRequest(@NotNull(message = "Choose the PM-JAY status") com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus status,
                               @Size(max = 30) @jakarta.validation.constraints.Pattern(regexp = "^[A-Za-z0-9-]*$",
                                       message = "PM-JAY ID may contain letters, digits and - only") String beneficiaryId) {
    }

    /** A hospital above the referring facility where the patient could be transferred, with PM-JAY empanelment. */
    public record TransferOption(UUID hospitalId, String hospitalName, FacilityLevel facilityLevel, String district,
                                 int distance, boolean pmjayEmpanelled, boolean currentHub) {
    }

    /** {@code doctorId}: a roster doctor to assign (coordinator, needs appointment.manage); empty = the caller. */
    public record AcceptReferralRequest(UUID doctorId, @Size(max = 200) String doctorName) {
    }

    public record ReasonRequest(@NotBlank(message = "Give a reason") @Size(max = 500) String reason) {
    }

    public record AdviceRequest(@Size(max = 2000) String assessment,
                                @NotBlank(message = "Write the advice for the referring doctor") @Size(max = 4000) String advice,
                                @Size(max = 2000) String suggestedMedicines,
                                @Size(max = 1000) String investigations,
                                @Size(max = 500) String followUp,
                                Boolean transferRecommended) {
    }

    public record CloseReferralRequest(@Size(max = 500) String note) {
    }

    public record ReferralResponse(UUID id, String referralNumber, UUID fromHospitalId, String fromHospitalName,
                                   UUID toHospitalId, String toHospitalName, boolean escalated, int escalationCount,
                                   Specialty specialty, ReferralPriority priority, ReferralMode mode,
                                   TeleReferralStatus status, boolean overdue, Instant dueAt,
                                   UUID patientId, String patientName, String patientUhid, String patientGender,
                                   LocalDate patientDateOfBirth, String patientMobile, UUID spokeEncounterId,
                                   String chiefComplaint, String history, String vitals, String provisionalDiagnosis,
                                   String question, ConsentMode consentMode, Instant consentRecordedAt,
                                   UUID referredByStaffId, String referredByName, UUID assignedDoctorId,
                                   String assignedDoctorName, Instant acceptedAt, UUID sessionId, String assessment,
                                   String advice, String suggestedMedicines, String investigations, String followUp,
                                   boolean transferRecommended, Instant advisedAt, String declineReason,
                                   String cancelReason, String closingNote, Instant closedAt, Instant createdAt,
                                   long version, String side, com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage,
                                   com.tattvamedha.moms.telemedicine.entity.enums.PmjayStatus pmjayStatus, String pmjayBeneficiaryId, Instant pmjayCheckedAt,
                                   String pmjayCheckedByName, int attachmentCount, int unreviewedCount,
                                   String infoRequest, Instant infoRequestedAt, Instant infoProvidedAt) {

        /** {@code side}: SPOKE or HUB, as seen by the caller's hospital. */
        public static ReferralResponse of(TeleReferral r, Instant now, String side) {
            boolean overdue = r.getStatus() == TeleReferralStatus.REQUESTED && r.getDueAt().isBefore(now);
            return new ReferralResponse(r.getId(), r.getReferralNumber(), r.getFromHospitalId(), r.getFromHospitalName(),
                    r.getToHospitalId(), r.getToHospitalName(), r.getEscalationCount() > 0, r.getEscalationCount(),
                    r.getSpecialty(), r.getPriority(), r.getMode(), r.getStatus(), overdue, r.getDueAt(),
                    r.getPatientId(), r.getPatientName(), r.getPatientUhid(), r.getPatientGender(),
                    r.getPatientDateOfBirth(), r.getPatientMobile(), r.getSpokeEncounterId(), r.getChiefComplaint(),
                    r.getHistory(), r.getVitals(), r.getProvisionalDiagnosis(), r.getQuestion(), r.getConsentMode(),
                    r.getConsentRecordedAt(), r.getReferredByStaffId(), r.getReferredByName(), r.getAssignedDoctorId(),
                    r.getAssignedDoctorName(), r.getAcceptedAt(), r.getSessionId(), r.getAssessment(), r.getAdvice(),
                    r.getSuggestedMedicines(), r.getInvestigations(), r.getFollowUp(), r.isTransferRecommended(),
                    r.getAdvisedAt(), r.getDeclineReason(), r.getCancelReason(), r.getClosingNote(), r.getClosedAt(),
                    r.getCreatedAt(), r.getVersion(), side, r.getServicePackage(), r.getPmjayStatus(),
                    r.getPmjayBeneficiaryId(), r.getPmjayCheckedAt(), r.getPmjayCheckedByName(), r.getAttachmentCount(),
                    r.getUnreviewedCount(), r.getInfoRequest(), r.getInfoRequestedAt(), r.getInfoProvidedAt());
        }
    }

    public record ReferralEventResponse(String eventType, UUID hospitalId, String actorName, String note, Instant occurredAt) {

        public static ReferralEventResponse of(TeleReferralEvent e) {
            return new ReferralEventResponse(e.getEventType(), e.getHospitalId(), e.getActorName(), e.getNote(), e.getOccurredAt());
        }
    }

    /** A hub the caller's facility may refer to, with who is on duty there now. */
    public record HubOption(UUID hospitalId, String hospitalName, FacilityLevel facilityLevel, String district,
                            int distance, List<Specialty> specialties, List<OnDuty> onDutyNow) {
    }

    public record OnDuty(UUID doctorId, String doctorName, Specialty specialty, LocalTime until) {
    }

    // ------------------------------------------------------------------ roster

    public record RosterRequest(@NotNull(message = "Choose the specialty") Specialty specialty,
                                @NotNull(message = "Choose the doctor") UUID doctorId,
                                @Size(max = 200) String doctorName,
                                DayOfWeek dayOfWeek,
                                @NotNull(message = "Give the start time") LocalTime startTime,
                                @NotNull(message = "Give the end time") LocalTime endTime,
                                Boolean active) {
    }

    public record RosterResponse(UUID id, Specialty specialty, UUID doctorId, String doctorName, DayOfWeek dayOfWeek,
                                 LocalTime startTime, LocalTime endTime, boolean active, boolean onDutyNow, long version) {

        public static RosterResponse of(TeleRosterEntry e, boolean onDutyNow) {
            return new RosterResponse(e.getId(), e.getSpecialty(), e.getDoctorId(), e.getDoctorName(), e.getDayOfWeek(),
                    e.getStartTime(), e.getEndTime(), e.isActive(), onDutyNow, e.getVersion());
        }
    }

    // ------------------------------------------------------------------ store-and-forward

    /** Links a file already uploaded to the central file store (category TELE_ATTACHMENT, owner = the referral). */
    public record AttachmentRequest(@NotNull(message = "Upload the file first") UUID fileId,
                                    @NotNull(message = "Choose what the file shows") com.tattvamedha.moms.telemedicine.entity.enums.AttachmentKind kind,
                                    @Size(max = 500) String description,
                                    Instant capturedAt) {
    }

    public record FindingRequest(@NotBlank(message = "Write what you see in this file") @Size(max = 2000) String finding) {
    }

    public record InfoRequest(@NotBlank(message = "Write what you need from the referring facility") @Size(max = 1000) String question) {
    }

    public record InfoReplyRequest(@NotBlank(message = "Write a short reply") @Size(max = 1000) String reply) {
    }

    public record AttachmentResponse(UUID id, UUID fileId, com.tattvamedha.moms.telemedicine.entity.enums.AttachmentKind kind,
                                     String originalFilename, String contentType, long sizeBytes, String description,
                                     Instant capturedAt, String side, String uploadedByName, Instant uploadedAt,
                                     String finding, String reviewedByName, Instant reviewedAt, long version) {

        public static AttachmentResponse of(com.tattvamedha.moms.telemedicine.entity.TeleReferralAttachment a) {
            return new AttachmentResponse(a.getId(), a.getFileId(), a.getKind(), a.getOriginalFilename(), a.getContentType(),
                    a.getSizeBytes(), a.getDescription(), a.getCapturedAt(), a.getSide(), a.getUploadedByName(), a.getCreatedAt(),
                    a.getFinding(), a.getReviewedByName(), a.getReviewedAt(), a.getVersion());
        }
    }

    // ------------------------------------------------------------------ dashboard

    public record HubReferralStats(UUID hospitalId, String hospitalName, long received, long advised, long declined,
                                   long open, long overdue, Double averageMinutesToAccept) {
    }
}
