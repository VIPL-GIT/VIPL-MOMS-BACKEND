package com.tattvamedha.moms.appointment.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentPriority;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.VisitType;

/** API representation of Appointment. */
public record AppointmentResponse(
        UUID id,
        UUID tenantId,
        UUID hospitalId,
        String appointmentNumber,
        UUID patientId,
        String patientName,
        String patientUhid,
        String patientMrn,
        String patientMobile,
        UUID doctorId,
        String doctorName,
        UUID departmentId,
        UUID scheduleId,
        LocalDate appointmentDate,
        LocalTime startTime,
        LocalTime endTime,
        Integer slotSequence,
        VisitType visitType,
        BookingSource bookingSource,
        AppointmentPriority priority,
        AppointmentStatus status,
        String reasonForVisit,
        Integer tokenNumber,
        Instant checkedInAt,
        Instant consultationStartedAt,
        Instant completedAt,
        Instant cancelledAt,
        String cancellationReason,
        UUID rescheduledFromId,
        UUID rescheduledToId,
        UUID encounterId,
        UUID consultationServiceId,
        BigDecimal consultationFee,
        boolean chargePosted,
        Instant createdAt,
        Instant updatedAt,
        long version,
        UUID roomId,
        String locationLabel,
        Instant holdExpiresAt,
        String paymentStatus,
        String paymentReference) {
}
