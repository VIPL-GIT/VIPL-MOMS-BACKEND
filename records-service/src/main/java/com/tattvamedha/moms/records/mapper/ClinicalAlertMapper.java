package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.response.ClinicalAlertResponse;
import com.tattvamedha.moms.records.dto.request.ClinicalAlertRequest;
import com.tattvamedha.moms.records.entity.ClinicalAlert;
import org.mapstruct.*;

/** MapStruct mapper for Clinical alert. */
@Mapper(config = PlatformMapperConfig.class)
public interface ClinicalAlertMapper {

    
    ClinicalAlertResponse toResponse(ClinicalAlert entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "patientId", source = "patientId")
    @Mapping(target = "alertType", source = "alertType")
    @Mapping(target = "message", source = "message")
    @Mapping(target = "severity", source = "severity")
    @Mapping(target = "validUntil", source = "validUntil")
    ClinicalAlert toEntity(ClinicalAlertRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "alertType", source = "alertType")
    @Mapping(target = "message", source = "message")
    @Mapping(target = "severity", source = "severity")
    @Mapping(target = "validUntil", source = "validUntil")
    void update(ClinicalAlertRequest request, @MappingTarget ClinicalAlert entity);
}
