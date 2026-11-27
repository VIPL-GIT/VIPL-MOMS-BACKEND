package com.tattvamedha.moms.appointment.mapper;

import com.tattvamedha.moms.appointment.dto.response.DoctorScheduleResponse;
import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleRequest;
import com.tattvamedha.moms.appointment.entity.DoctorSchedule;
import org.mapstruct.*;

/** MapStruct mapper for Doctor schedule. */
@Mapper(config = PlatformMapperConfig.class)
public interface DoctorScheduleMapper {

    
    DoctorScheduleResponse toResponse(DoctorSchedule entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "doctorId", source = "doctorId")
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "dayOfWeek", source = "dayOfWeek")
    @Mapping(target = "startTime", source = "startTime")
    @Mapping(target = "endTime", source = "endTime")
    @Mapping(target = "slotMinutes", source = "slotMinutes")
    @Mapping(target = "maxPatientsPerSlot", source = "maxPatientsPerSlot")
    @Mapping(target = "consultationServiceId", source = "consultationServiceId")
    @Mapping(target = "validFrom", source = "validFrom")
    @Mapping(target = "validTo", source = "validTo")
    @Mapping(target = "location", source = "location")
    DoctorSchedule toEntity(DoctorScheduleRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "departmentId", source = "departmentId")
    @Mapping(target = "dayOfWeek", source = "dayOfWeek")
    @Mapping(target = "startTime", source = "startTime")
    @Mapping(target = "endTime", source = "endTime")
    @Mapping(target = "slotMinutes", source = "slotMinutes")
    @Mapping(target = "maxPatientsPerSlot", source = "maxPatientsPerSlot")
    @Mapping(target = "consultationServiceId", source = "consultationServiceId")
    @Mapping(target = "validFrom", source = "validFrom")
    @Mapping(target = "validTo", source = "validTo")
    @Mapping(target = "location", source = "location")
    void update(DoctorScheduleRequest request, @MappingTarget DoctorSchedule entity);
}
