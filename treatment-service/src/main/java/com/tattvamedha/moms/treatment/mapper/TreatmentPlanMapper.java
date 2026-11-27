package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.TreatmentPlanResponse;
import com.tattvamedha.moms.treatment.dto.request.TreatmentPlanRequest;
import com.tattvamedha.moms.treatment.entity.TreatmentPlan;
import org.mapstruct.*;

/** MapStruct mapper for Treatment plan. */
@Mapper(config = PlatformMapperConfig.class)
public interface TreatmentPlanMapper {

    @Mapping(target = "encounterId", source = "encounter.id")
    TreatmentPlanResponse toResponse(TreatmentPlan entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "plan", source = "plan")
    @Mapping(target = "goals", source = "goals")
    @Mapping(target = "startDate", source = "startDate")
    @Mapping(target = "endDate", source = "endDate")
    TreatmentPlan toEntity(TreatmentPlanRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "plan", source = "plan")
    @Mapping(target = "goals", source = "goals")
    @Mapping(target = "startDate", source = "startDate")
    @Mapping(target = "endDate", source = "endDate")
    void update(TreatmentPlanRequest request, @MappingTarget TreatmentPlan entity);
}
