package com.tattvamedha.moms.appointment.mapper;

import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleRequest;
import com.tattvamedha.moms.appointment.dto.response.DoctorScheduleResponse;
import com.tattvamedha.moms.appointment.entity.DoctorSchedule;
import com.tattvamedha.moms.appointment.entity.enums.ScheduleStatus;
import com.tattvamedha.moms.appointment.entity.enums.Weekday;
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
public class DoctorScheduleMapperImpl implements DoctorScheduleMapper {

    @Override
    public DoctorScheduleResponse toResponse(DoctorSchedule entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID doctorId = null;
        String doctorName = null;
        UUID departmentId = null;
        Weekday dayOfWeek = null;
        LocalTime startTime = null;
        LocalTime endTime = null;
        Integer slotMinutes = null;
        Integer maxPatientsPerSlot = null;
        UUID consultationServiceId = null;
        LocalDate validFrom = null;
        LocalDate validTo = null;
        String location = null;
        ScheduleStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;
        UUID roomId = null;
        String locationLabel = null;
        int roomCapacity = 0;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        doctorId = entity.getDoctorId();
        doctorName = entity.getDoctorName();
        departmentId = entity.getDepartmentId();
        dayOfWeek = entity.getDayOfWeek();
        startTime = entity.getStartTime();
        endTime = entity.getEndTime();
        slotMinutes = entity.getSlotMinutes();
        maxPatientsPerSlot = entity.getMaxPatientsPerSlot();
        consultationServiceId = entity.getConsultationServiceId();
        validFrom = entity.getValidFrom();
        validTo = entity.getValidTo();
        location = entity.getLocation();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();
        roomId = entity.getRoomId();
        locationLabel = entity.getLocationLabel();
        roomCapacity = entity.getRoomCapacity();

        DoctorScheduleResponse doctorScheduleResponse = new DoctorScheduleResponse( id, tenantId, hospitalId, doctorId, doctorName, departmentId, dayOfWeek, startTime, endTime, slotMinutes, maxPatientsPerSlot, consultationServiceId, validFrom, validTo, location, status, createdAt, updatedAt, version, roomId, locationLabel, roomCapacity );

        return doctorScheduleResponse;
    }

    @Override
    public DoctorSchedule toEntity(DoctorScheduleRequest request) {
        if ( request == null ) {
            return null;
        }

        DoctorSchedule doctorSchedule = new DoctorSchedule();

        doctorSchedule.setDoctorId( request.doctorId() );
        doctorSchedule.setDepartmentId( request.departmentId() );
        doctorSchedule.setDayOfWeek( request.dayOfWeek() );
        doctorSchedule.setStartTime( request.startTime() );
        doctorSchedule.setEndTime( request.endTime() );
        doctorSchedule.setSlotMinutes( request.slotMinutes() );
        doctorSchedule.setMaxPatientsPerSlot( request.maxPatientsPerSlot() );
        doctorSchedule.setConsultationServiceId( request.consultationServiceId() );
        doctorSchedule.setValidFrom( request.validFrom() );
        doctorSchedule.setValidTo( request.validTo() );
        doctorSchedule.setLocation( request.location() );

        return doctorSchedule;
    }

    @Override
    public void update(DoctorScheduleRequest request, DoctorSchedule entity) {
        if ( request == null ) {
            return;
        }

        entity.setDepartmentId( request.departmentId() );
        entity.setDayOfWeek( request.dayOfWeek() );
        entity.setStartTime( request.startTime() );
        entity.setEndTime( request.endTime() );
        entity.setSlotMinutes( request.slotMinutes() );
        entity.setMaxPatientsPerSlot( request.maxPatientsPerSlot() );
        entity.setConsultationServiceId( request.consultationServiceId() );
        entity.setValidFrom( request.validFrom() );
        entity.setValidTo( request.validTo() );
        entity.setLocation( request.location() );
    }
}
