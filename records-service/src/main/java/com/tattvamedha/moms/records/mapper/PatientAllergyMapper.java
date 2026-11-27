package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.response.PatientAllergyResponse;
import com.tattvamedha.moms.records.dto.request.PatientAllergyRequest;
import com.tattvamedha.moms.records.entity.PatientAllergy;
import org.mapstruct.*;

/** MapStruct mapper for Allergy. */
@Mapper(config = PlatformMapperConfig.class)
public interface PatientAllergyMapper {

    
    PatientAllergyResponse toResponse(PatientAllergy entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "patientId", source = "patientId")
    @Mapping(target = "allergen", source = "allergen")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "medicineId", source = "medicineId")
    @Mapping(target = "reaction", source = "reaction")
    @Mapping(target = "severity", source = "severity")
    @Mapping(target = "verification", source = "verification")
    @Mapping(target = "onsetDate", source = "onsetDate")
    @Mapping(target = "notes", source = "notes")
    PatientAllergy toEntity(PatientAllergyRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "allergen", source = "allergen")
    @Mapping(target = "category", source = "category")
    @Mapping(target = "medicineId", source = "medicineId")
    @Mapping(target = "reaction", source = "reaction")
    @Mapping(target = "severity", source = "severity")
    @Mapping(target = "verification", source = "verification")
    @Mapping(target = "onsetDate", source = "onsetDate")
    @Mapping(target = "notes", source = "notes")
    void update(PatientAllergyRequest request, @MappingTarget PatientAllergy entity);
}
