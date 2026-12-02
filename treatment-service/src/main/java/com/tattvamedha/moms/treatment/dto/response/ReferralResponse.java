package com.tattvamedha.moms.treatment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.treatment.entity.enums.OrderPriority;
import com.tattvamedha.moms.treatment.entity.enums.ReferralStatus;
import com.tattvamedha.moms.treatment.entity.enums.ReferralType;

/** API representation of Referral. */
public record ReferralResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        UUID encounterId,
        UUID patientId,
        ReferralType referralType,
        UUID toDepartmentId,
        UUID toDoctorId,
        String externalFacility,
        String reason,
        OrderPriority priority,
        ReferralStatus status,
        UUID referringDoctorId,
        String referringDoctorName,
        String patientName,
        String patientUhid,
        String toDepartmentName,
        String toDoctorName,
        Instant respondedAt,
        String responseNote,
        Instant completedAt,
        UUID seenEncounterId,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID admissionId,
        UUID requestingDepartmentId,
        String requestingDepartmentName,
        UUID relatedProblemId,
        String clinicalContext,
        Instant assignedAt,
        String deferredReason,
        Instant consultationStartedAt,
        String consultationFindings,
        String consultationAssessment,
        String consultationRecommendations,
        String followUpInstructions,
        String completedByName,
        String closedReason,
        Instant targetResponseAt) {
}
