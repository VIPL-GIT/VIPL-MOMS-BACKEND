package com.tattvamedha.moms.radiology.mapper;

import com.tattvamedha.moms.radiology.dto.response.ImagingExaminationResponse;
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationRequest;
import com.tattvamedha.moms.radiology.entity.ImagingExamination;
import org.mapstruct.*;

/** MapStruct mapper for Imaging examination. */
@Mapper(config = PlatformMapperConfig.class)
public interface ImagingExaminationMapper {

    
    ImagingExaminationResponse toResponse(ImagingExamination entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "code", source = "code")
    @Mapping(target = "name", source = "name")
    @Mapping(target = "serviceId", source = "serviceId")
    @Mapping(target = "modality", source = "modality")
    @Mapping(target = "bodyPart", source = "bodyPart")
    @Mapping(target = "contrastRequired", source = "contrastRequired")
    @Mapping(target = "preparationInstructions", source = "preparationInstructions")
    @Mapping(target = "durationMinutes", source = "durationMinutes")
    ImagingExamination toEntity(ImagingExaminationRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "name", source = "name")
    @Mapping(target = "serviceId", source = "serviceId")
    @Mapping(target = "modality", source = "modality")
    @Mapping(target = "bodyPart", source = "bodyPart")
    @Mapping(target = "contrastRequired", source = "contrastRequired")
    @Mapping(target = "preparationInstructions", source = "preparationInstructions")
    @Mapping(target = "durationMinutes", source = "durationMinutes")
    void update(ImagingExaminationRequest request, @MappingTarget ImagingExamination entity);
}
