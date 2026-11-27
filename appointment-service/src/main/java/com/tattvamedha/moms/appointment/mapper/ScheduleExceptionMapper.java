package com.tattvamedha.moms.appointment.mapper;

import com.tattvamedha.moms.appointment.dto.response.ScheduleExceptionResponse;
import com.tattvamedha.moms.appointment.dto.request.ScheduleExceptionRequest;
import com.tattvamedha.moms.appointment.entity.ScheduleException;
import org.mapstruct.*;

/** MapStruct mapper for Schedule exception. */
@Mapper(config = PlatformMapperConfig.class)
public interface ScheduleExceptionMapper {

    
    ScheduleExceptionResponse toResponse(ScheduleException entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "doctorId", source = "doctorId")
    @Mapping(target = "exceptionDate", source = "exceptionDate")
    @Mapping(target = "fullDay", source = "fullDay")
    @Mapping(target = "startTime", source = "startTime")
    @Mapping(target = "endTime", source = "endTime")
    @Mapping(target = "exceptionType", source = "exceptionType")
    @Mapping(target = "reason", source = "reason")
    ScheduleException toEntity(ScheduleExceptionRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "exceptionDate", source = "exceptionDate")
    @Mapping(target = "fullDay", source = "fullDay")
    @Mapping(target = "startTime", source = "startTime")
    @Mapping(target = "endTime", source = "endTime")
    @Mapping(target = "exceptionType", source = "exceptionType")
    @Mapping(target = "reason", source = "reason")
    void update(ScheduleExceptionRequest request, @MappingTarget ScheduleException entity);
}
