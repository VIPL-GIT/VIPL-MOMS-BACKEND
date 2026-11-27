package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.response.LabTestDefinitionResponse;
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionRequest;
import com.tattvamedha.moms.laboratory.entity.LabTestDefinition;
import org.mapstruct.*;

/** MapStruct mapper for Lab test. */
@Mapper(config = PlatformMapperConfig.class)
public interface LabTestDefinitionMapper {

    
    LabTestDefinitionResponse toResponse(LabTestDefinition entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "serviceId", source = "serviceId")
    @Mapping(target = "section", source = "section")
    @Mapping(target = "specimenType", source = "specimenType")
    @Mapping(target = "container", source = "container")
    @Mapping(target = "turnaroundHours", source = "turnaroundHours")
    @Mapping(target = "method", source = "method")
    LabTestDefinition toEntity(LabTestDefinitionRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "serviceId", source = "serviceId")
    @Mapping(target = "section", source = "section")
    @Mapping(target = "specimenType", source = "specimenType")
    @Mapping(target = "container", source = "container")
    @Mapping(target = "turnaroundHours", source = "turnaroundHours")
    @Mapping(target = "method", source = "method")
    void update(LabTestDefinitionRequest request, @MappingTarget LabTestDefinition entity);
}
