package com.tattvamedha.moms.appointment.mapper;

import com.tattvamedha.moms.appointment.dto.response.AppointmentResponse;
import com.tattvamedha.moms.appointment.entity.Appointment;
import com.tattvamedha.moms.appointment.entity.DoctorSchedule;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentPriority;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.appointment.entity.enums.BookingSource;
import com.tattvamedha.moms.appointment.entity.enums.VisitType;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:57+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class AppointmentMapperImpl implements AppointmentMapper {

    @Override
    public AppointmentResponse toResponse(Appointment entity) {
        if ( entity == null ) {
            return null;
        }

        UUID scheduleId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String appointmentNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        String patientMrn = null;
        String patientMobile = null;
        UUID doctorId = null;
        String doctorName = null;
        UUID departmentId = null;
        LocalDate appointmentDate = null;
        LocalTime startTime = null;
        LocalTime endTime = null;
        Integer slotSequence = null;
        VisitType visitType = null;
        BookingSource bookingSource = null;
        AppointmentPriority priority = null;
        AppointmentStatus status = null;
        String reasonForVisit = null;
        Integer tokenNumber = null;
        Instant checkedInAt = null;
        Instant consultationStartedAt = null;
        Instant completedAt = null;
        Instant cancelledAt = null;
        String cancellationReason = null;
        UUID rescheduledFromId = null;
        UUID rescheduledToId = null;
        UUID encounterId = null;
        UUID consultationServiceId = null;
        BigDecimal consultationFee = null;
        boolean chargePosted = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        UUID roomId = null;
        String locationLabel = null;

        scheduleId = entityScheduleId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        appointmentNumber = entity.getAppointmentNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        patientMrn = entity.getPatientMrn();
        patientMobile = entity.getPatientMobile();
        doctorId = entity.getDoctorId();
        doctorName = entity.getDoctorName();
        departmentId = entity.getDepartmentId();
        appointmentDate = entity.getAppointmentDate();
        startTime = entity.getStartTime();
        endTime = entity.getEndTime();
        slotSequence = entity.getSlotSequence();
        visitType = entity.getVisitType();
        bookingSource = entity.getBookingSource();
        priority = entity.getPriority();
        status = entity.getStatus();
        reasonForVisit = entity.getReasonForVisit();
        tokenNumber = entity.getTokenNumber();
        checkedInAt = entity.getCheckedInAt();
        consultationStartedAt = entity.getConsultationStartedAt();
        completedAt = entity.getCompletedAt();
        cancelledAt = entity.getCancelledAt();
        cancellationReason = entity.getCancellationReason();
        rescheduledFromId = entity.getRescheduledFromId();
        rescheduledToId = entity.getRescheduledToId();
        encounterId = entity.getEncounterId();
        consultationServiceId = entity.getConsultationServiceId();
        consultationFee = entity.getConsultationFee();
        chargePosted = entity.isChargePosted();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        roomId = entity.getRoomId();
        locationLabel = entity.getLocationLabel();

        AppointmentResponse appointmentResponse = new AppointmentResponse( id, tenantId, hospitalId, appointmentNumber, patientId, patientName, patientUhid, patientMrn, patientMobile, doctorId, doctorName, departmentId, scheduleId, appointmentDate, startTime, endTime, slotSequence, visitType, bookingSource, priority, status, reasonForVisit, tokenNumber, checkedInAt, consultationStartedAt, completedAt, cancelledAt, cancellationReason, rescheduledFromId, rescheduledToId, encounterId, consultationServiceId, consultationFee, chargePosted, createdAt, updatedAt, version, roomId, locationLabel );

        return appointmentResponse;
    }

    private UUID entityScheduleId(Appointment appointment) {
        DoctorSchedule schedule = appointment.getSchedule();
        if ( schedule == null ) {
            return null;
        }
        return schedule.getId();
    }
}
