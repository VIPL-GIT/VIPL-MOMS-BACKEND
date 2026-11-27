package com.tattvamedha.moms.appointment.mapper;

import com.tattvamedha.moms.appointment.dto.request.ScheduleExceptionRequest;
import com.tattvamedha.moms.appointment.dto.response.ScheduleExceptionResponse;
import com.tattvamedha.moms.appointment.entity.ScheduleException;
import com.tattvamedha.moms.appointment.entity.enums.ExceptionType;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:58+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ScheduleExceptionMapperImpl implements ScheduleExceptionMapper {

    @Override
    public ScheduleExceptionResponse toResponse(ScheduleException entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID doctorId = null;
        LocalDate exceptionDate = null;
        boolean fullDay = false;
        LocalTime startTime = null;
        LocalTime endTime = null;
        ExceptionType exceptionType = null;
        String reason = null;
        boolean active = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        doctorId = entity.getDoctorId();
        exceptionDate = entity.getExceptionDate();
        fullDay = entity.isFullDay();
        startTime = entity.getStartTime();
        endTime = entity.getEndTime();
        exceptionType = entity.getExceptionType();
        reason = entity.getReason();
        active = entity.isActive();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ScheduleExceptionResponse scheduleExceptionResponse = new ScheduleExceptionResponse( id, tenantId, hospitalId, doctorId, exceptionDate, fullDay, startTime, endTime, exceptionType, reason, active, createdAt, updatedAt, version );

        return scheduleExceptionResponse;
    }

    @Override
    public ScheduleException toEntity(ScheduleExceptionRequest request) {
        if ( request == null ) {
            return null;
        }

        ScheduleException scheduleException = new ScheduleException();

        scheduleException.setDoctorId( request.doctorId() );
        scheduleException.setExceptionDate( request.exceptionDate() );
        if ( request.fullDay() != null ) {
            scheduleException.setFullDay( request.fullDay() );
        }
        scheduleException.setStartTime( request.startTime() );
        scheduleException.setEndTime( request.endTime() );
        scheduleException.setExceptionType( request.exceptionType() );
        scheduleException.setReason( request.reason() );

        return scheduleException;
    }

    @Override
    public void update(ScheduleExceptionRequest request, ScheduleException entity) {
        if ( request == null ) {
            return;
        }

        entity.setExceptionDate( request.exceptionDate() );
        if ( request.fullDay() != null ) {
            entity.setFullDay( request.fullDay() );
        }
        entity.setStartTime( request.startTime() );
        entity.setEndTime( request.endTime() );
        entity.setExceptionType( request.exceptionType() );
        entity.setReason( request.reason() );
    }
}
