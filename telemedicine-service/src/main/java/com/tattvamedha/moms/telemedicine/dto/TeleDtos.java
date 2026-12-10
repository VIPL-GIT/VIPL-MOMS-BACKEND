package com.tattvamedha.moms.telemedicine.dto;

import com.tattvamedha.moms.telemedicine.entity.TeleFacility;
import com.tattvamedha.moms.telemedicine.entity.TeleSession;
import com.tattvamedha.moms.telemedicine.entity.TeleSessionEvent;
import com.tattvamedha.moms.telemedicine.entity.enums.ConsentMode;
import com.tattvamedha.moms.telemedicine.entity.enums.FacilityLevel;
import com.tattvamedha.moms.telemedicine.entity.enums.ParticipantRole;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionMode;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;

/** Requests and responses of the telemedicine API. */
public final class TeleDtos {

    private TeleDtos() {
    }

    // ------------------------------------------------------------------ sessions

    public record OpenSessionRequest(@NotNull(message = "Choose the appointment") UUID appointmentId,
                                     SessionMode mode,
                                     Boolean notifyPatient) {
    }

    /** Ayushman Arogya Mandir service package of the consultation; empty clears it. */
    public record ServicePackageRequest(com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage) {
    }

    public record ConsentRequest(@NotNull(message = "Say how consent was obtained") ConsentMode mode) {
    }

    /** {@code role}: DOCTOR (default when the caller may consult) or ASSISTANT (health worker with the patient). */
    public record StaffJoinRequest(ParticipantRole role, Boolean audioOnly) {
    }

    public record EndSessionRequest(@Size(max = 500) String note) {
    }

    public record CancelSessionRequest(@NotBlank(message = "Give a reason") @Size(max = 500) String reason) {
    }

    public record ModeRequest(@NotNull SessionMode mode) {
    }

    public record SessionResponse(UUID id, UUID tenantId, UUID hospitalId, String sessionNumber, UUID appointmentId,
                                  String appointmentNumber, UUID patientId, String patientName, String patientUhid,
                                  UUID doctorId, String doctorName, UUID departmentId, LocalDate scheduledDate,
                                  LocalTime scheduledStart, LocalTime scheduledEnd, SessionMode mode,
                                  SessionStatus status, String provider, ConsentMode consentMode,
                                  Instant consentRecordedAt, Instant doctorJoinedAt, Instant patientJoinedAt,
                                  Instant assistedJoinedAt, Instant startedAt, Instant endedAt, String endNote,
                                  String cancelledReason, Long durationMinutes, UUID referralId,
                                  com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage, Instant createdAt, long version) {

        public static SessionResponse of(TeleSession s) {
            Long minutes = s.getStartedAt() != null && s.getEndedAt() != null
                    ? java.time.Duration.between(s.getStartedAt(), s.getEndedAt()).toMinutes() : null;
            return new SessionResponse(s.getId(), s.getTenantId(), s.getHospitalId(), s.getSessionNumber(),
                    s.getAppointmentId(), s.getAppointmentNumber(), s.getPatientId(), s.getPatientName(),
                    s.getPatientUhid(), s.getDoctorId(), s.getDoctorName(), s.getDepartmentId(), s.getScheduledDate(),
                    s.getScheduledStart(), s.getScheduledEnd(), s.getMode(), s.getStatus(), s.getProvider().name(),
                    s.getConsentMode(), s.getConsentRecordedAt(), s.getDoctorJoinedAt(), s.getPatientJoinedAt(),
                    s.getAssistedJoinedAt(), s.getStartedAt(), s.getEndedAt(), s.getEndNote(), s.getCancelledReason(),
                    minutes, s.getReferralId(), s.getServicePackage(), s.getCreatedAt(), s.getVersion());
        }
    }

    /** What the MOMS Patient app shows: no staff identifiers, no internal notes. */
    public record PatientSessionResponse(UUID id, UUID hospitalId, String sessionNumber, UUID appointmentId,
                                         String appointmentNumber, UUID patientId, String patientName,
                                         String doctorName, LocalDate scheduledDate, LocalTime scheduledStart,
                                         SessionMode mode, SessionStatus status, boolean doctorInRoom,
                                         boolean canJoinNow, Instant joinOpensAt) {
    }

    public record SessionEventResponse(String eventType, ParticipantRole actorRole, String actorName, String note,
                                       Instant occurredAt) {

        public static SessionEventResponse of(TeleSessionEvent e) {
            return new SessionEventResponse(e.getEventType(), e.getActorRole(), e.getActorName(), e.getNote(),
                    e.getOccurredAt());
        }
    }

    // ------------------------------------------------------------------ network

    public record FacilityRequest(@NotBlank(message = "Give the hospital name") @Size(max = 250) String hospitalName,
                                  @NotNull(message = "Choose the facility level") FacilityLevel facilityLevel,
                                  UUID parentHospitalId,
                                  Boolean hub,
                                  @Size(max = 40) @Pattern(regexp = "^[A-Za-z0-9_-]*$", message = "HFR ID may contain letters, digits, - and _ only") String hfrId,
                                  @Size(max = 120) String district,
                                  Boolean active,
                                  Boolean pmjayEmpanelled,
                                  Boolean aamDesignated) {
    }

    public record FacilityResponse(UUID id, UUID hospitalId, String hospitalName, FacilityLevel facilityLevel,
                                   UUID parentHospitalId, String parentHospitalName, boolean hub, String hfrId,
                                   String district, boolean active, boolean pmjayEmpanelled, boolean aamDesignated,
                                   long spokes, long version) {

        public static FacilityResponse of(TeleFacility f, String parentName, long spokes) {
            return new FacilityResponse(f.getId(), f.getHospitalId(), f.getHospitalName(), f.getFacilityLevel(),
                    f.getParentHospitalId(), parentName, f.isHub(), f.getHfrId(), f.getDistrict(), f.isActive(),
                    f.isPmjayEmpanelled(), f.isAamDesignated(), spokes, f.getVersion());
        }
    }

    // ------------------------------------------------------------------ dashboard

    public record FacilityStats(UUID hospitalId, String hospitalName, FacilityLevel facilityLevel, String district,
                                long total, long completed, long cancelled, long open, Double averageMinutes,
                                boolean aamDesignated, long referralsSent) {
    }

    /** Teleconsultations and referrals per Ayushman Arogya Mandir service package (untagged ones are not counted). */
    public record PackageStats(com.tattvamedha.moms.telemedicine.entity.enums.AamServicePackage servicePackage, long teleconsultations, long referrals) {
    }

    public record DashboardResponse(LocalDate from, LocalDate to, long total, long completed, long cancelled,
                                    long open, Double averageMinutes, List<FacilityStats> facilities,
                                    List<com.tattvamedha.moms.telemedicine.dto.ReferralDtos.HubReferralStats> referrals,
                                    List<PackageStats> servicePackages) {
    }
}
