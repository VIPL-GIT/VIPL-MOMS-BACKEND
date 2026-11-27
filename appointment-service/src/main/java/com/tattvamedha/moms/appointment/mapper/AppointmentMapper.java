package com.tattvamedha.moms.appointment.mapper;

import com.tattvamedha.moms.appointment.dto.response.AppointmentResponse;

import com.tattvamedha.moms.appointment.entity.Appointment;
import org.mapstruct.*;

/** MapStruct mapper for Appointment. */
@Mapper(config = PlatformMapperConfig.class)
public interface AppointmentMapper {

    @Mapping(target = "scheduleId", source = "schedule.id")
    AppointmentResponse toResponse(Appointment entity);
}
