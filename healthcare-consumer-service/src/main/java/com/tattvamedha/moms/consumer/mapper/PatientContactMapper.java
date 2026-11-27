package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.response.PatientContactResponse;
import com.tattvamedha.moms.consumer.dto.request.PatientContactRequest;
import com.tattvamedha.moms.consumer.entity.PatientContact;
import org.mapstruct.*;

/** MapStruct mapper for Patient contact. */
@Mapper(config = PlatformMapperConfig.class)
public interface PatientContactMapper {

    @Mapping(target = "patientId", source = "patient.id")
    PatientContactResponse toResponse(PatientContact entity);

    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "contactType", source = "contactType")
    @Mapping(target = "fullName", source = "fullName")
    @Mapping(target = "relationship", source = "relationship")
    @Mapping(target = "mobile", source = "mobile")
    @Mapping(target = "email", source = "email")
    @Mapping(target = "address", source = "address")
    @Mapping(target = "legalGuardian", source = "legalGuardian")
    @Mapping(target = "primaryContact", source = "primaryContact")
    PatientContact toEntity(PatientContactRequest request);

    /** Copies only client-editable fields; identity, scope, numbers, status and references are protected. */
    @BeanMapping(ignoreByDefault = true)
    @Mapping(target = "contactType", source = "contactType")
    @Mapping(target = "fullName", source = "fullName")
    @Mapping(target = "relationship", source = "relationship")
    @Mapping(target = "mobile", source = "mobile")
    @Mapping(target = "email", source = "email")
    @Mapping(target = "address", source = "address")
    @Mapping(target = "legalGuardian", source = "legalGuardian")
    @Mapping(target = "primaryContact", source = "primaryContact")
    void update(PatientContactRequest request, @MappingTarget PatientContact entity);
}
