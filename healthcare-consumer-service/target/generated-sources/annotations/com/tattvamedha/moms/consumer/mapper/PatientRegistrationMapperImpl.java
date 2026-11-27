package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.response.PatientRegistrationResponse;
import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.PatientRegistration;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationStatus;
import com.tattvamedha.moms.consumer.entity.enums.RegistrationType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:14+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PatientRegistrationMapperImpl implements PatientRegistrationMapper {

    @Override
    public PatientRegistrationResponse toResponse(PatientRegistration entity) {
        if ( entity == null ) {
            return null;
        }

        UUID patientId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String mrn = null;
        RegistrationType registrationType = null;
        Instant registeredAt = null;
        RegistrationStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        patientId = entityPatientId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        mrn = entity.getMrn();
        registrationType = entity.getRegistrationType();
        registeredAt = entity.getRegisteredAt();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PatientRegistrationResponse patientRegistrationResponse = new PatientRegistrationResponse( id, tenantId, hospitalId, patientId, mrn, registrationType, registeredAt, status, createdAt, updatedAt, version );

        return patientRegistrationResponse;
    }

    private UUID entityPatientId(PatientRegistration patientRegistration) {
        Patient patient = patientRegistration.getPatient();
        if ( patient == null ) {
            return null;
        }
        return patient.getId();
    }
}
