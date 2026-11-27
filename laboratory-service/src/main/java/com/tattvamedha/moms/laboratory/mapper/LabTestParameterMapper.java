package com.tattvamedha.moms.laboratory.mapper;

import com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse;
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterRequest;
import com.tattvamedha.moms.laboratory.entity.LabTestParameter;
import org.mapstruct.*;

/** MapStruct mapper for Test parameter. */
@Mapper(config = PlatformMapperConfig.class)
public interface LabTestParameterMapper {

    @Mapping(target = "testDefinitionId", source = "testDefinition.id")
    LabTestParameterResponse toResponse(LabTestParameter entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "unit", source = "unit")
    @Mapping(target = "resultType", source = "resultType")
    @Mapping(target = "referenceLow", source = "referenceLow")
    @Mapping(target = "referenceHigh", source = "referenceHigh")
    @Mapping(target = "criticalLow", source = "criticalLow")
    @Mapping(target = "criticalHigh", source = "criticalHigh")
    @Mapping(target = "referenceText", source = "referenceText")
    @Mapping(target = "sortOrder", source = "sortOrder")
    LabTestParameter toEntity(LabTestParameterRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "unit", source = "unit")
    @Mapping(target = "resultType", source = "resultType")
    @Mapping(target = "referenceLow", source = "referenceLow")
    @Mapping(target = "referenceHigh", source = "referenceHigh")
    @Mapping(target = "criticalLow", source = "criticalLow")
    @Mapping(target = "criticalHigh", source = "criticalHigh")
    @Mapping(target = "referenceText", source = "referenceText")
    @Mapping(target = "sortOrder", source = "sortOrder")
    void update(LabTestParameterRequest request, @MappingTarget LabTestParameter entity);
}
