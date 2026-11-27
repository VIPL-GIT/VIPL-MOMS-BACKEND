package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.response.PatientResponse;
import com.tattvamedha.moms.consumer.dto.request.PatientRequest;
import com.tattvamedha.moms.consumer.entity.Patient;
import org.mapstruct.*;

/** MapStruct mapper for Patient. */
@Mapper(config = PlatformMapperConfig.class)
public interface PatientMapper {

    
    PatientResponse toResponse(Patient entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "firstName", source = "firstName")
    @Mapping(target = "middleName", source = "middleName")
    @Mapping(target = "lastName", source = "lastName")
    @Mapping(target = "gender", source = "gender")
    @Mapping(target = "dateOfBirth", source = "dateOfBirth")
    @Mapping(target = "dateOfBirthEstimated", source = "dateOfBirthEstimated")
    @Mapping(target = "bloodGroup", source = "bloodGroup")
    @Mapping(target = "maritalStatus", source = "maritalStatus")
    @Mapping(target = "mobile", source = "mobile")
    @Mapping(target = "alternateMobile", source = "alternateMobile")
    @Mapping(target = "email", source = "email")
    @Mapping(target = "abhaNumber", source = "abhaNumber")
    @Mapping(target = "abhaAddress", source = "abhaAddress")
    @Mapping(target = "identityDocumentType", source = "identityDocumentType")
    @Mapping(target = "identityDocumentLast4", source = "identityDocumentLast4")
    @Mapping(target = "addressLine1", source = "addressLine1")
    @Mapping(target = "addressLine2", source = "addressLine2")
    @Mapping(target = "city", source = "city")
    @Mapping(target = "district", source = "district")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "postalCode", source = "postalCode")
    @Mapping(target = "country", source = "country")
    @Mapping(target = "preferredLanguage", source = "preferredLanguage")
    @Mapping(target = "occupation", source = "occupation")
    @Mapping(target = "confidential", source = "confidential")
    Patient toEntity(PatientRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "firstName", source = "firstName")
    @Mapping(target = "middleName", source = "middleName")
    @Mapping(target = "lastName", source = "lastName")
    @Mapping(target = "gender", source = "gender")
    @Mapping(target = "dateOfBirth", source = "dateOfBirth")
    @Mapping(target = "dateOfBirthEstimated", source = "dateOfBirthEstimated")
    @Mapping(target = "bloodGroup", source = "bloodGroup")
    @Mapping(target = "maritalStatus", source = "maritalStatus")
    @Mapping(target = "mobile", source = "mobile")
    @Mapping(target = "alternateMobile", source = "alternateMobile")
    @Mapping(target = "email", source = "email")
    @Mapping(target = "abhaNumber", source = "abhaNumber")
    @Mapping(target = "abhaAddress", source = "abhaAddress")
    @Mapping(target = "identityDocumentType", source = "identityDocumentType")
    @Mapping(target = "identityDocumentLast4", source = "identityDocumentLast4")
    @Mapping(target = "addressLine1", source = "addressLine1")
    @Mapping(target = "addressLine2", source = "addressLine2")
    @Mapping(target = "city", source = "city")
    @Mapping(target = "district", source = "district")
    @Mapping(target = "state", source = "state")
    @Mapping(target = "postalCode", source = "postalCode")
    @Mapping(target = "country", source = "country")
    @Mapping(target = "preferredLanguage", source = "preferredLanguage")
    @Mapping(target = "occupation", source = "occupation")
    @Mapping(target = "confidential", source = "confidential")
    void update(PatientRequest request, @MappingTarget Patient entity);
}
