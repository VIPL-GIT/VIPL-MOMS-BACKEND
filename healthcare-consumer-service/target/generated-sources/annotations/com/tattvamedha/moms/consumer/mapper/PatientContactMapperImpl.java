package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.request.PatientContactRequest;
import com.tattvamedha.moms.consumer.dto.response.PatientContactResponse;
import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.PatientContact;
import com.tattvamedha.moms.consumer.entity.enums.ContactType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;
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
public class PatientContactMapperImpl implements PatientContactMapper {

    @Override
    public PatientContactResponse toResponse(PatientContact entity) {
        if ( entity == null ) {
            return null;
        }

        UUID patientId = null;
        UUID id = null;
        UUID tenantId = null;
        ContactType contactType = null;
        String fullName = null;
        Relationship relationship = null;
        String mobile = null;
        String email = null;
        String address = null;
        boolean legalGuardian = false;
        boolean primaryContact = false;
        boolean active = false;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        patientId = entityPatientId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        contactType = entity.getContactType();
        fullName = entity.getFullName();
        relationship = entity.getRelationship();
        mobile = entity.getMobile();
        email = entity.getEmail();
        address = entity.getAddress();
        legalGuardian = entity.isLegalGuardian();
        primaryContact = entity.isPrimaryContact();
        active = entity.isActive();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PatientContactResponse patientContactResponse = new PatientContactResponse( id, tenantId, patientId, contactType, fullName, relationship, mobile, email, address, legalGuardian, primaryContact, active, createdAt, updatedAt, version );

        return patientContactResponse;
    }

    @Override
    public PatientContact toEntity(PatientContactRequest request) {
        if ( request == null ) {
            return null;
        }

        PatientContact patientContact = new PatientContact();

        patientContact.setContactType( request.contactType() );
        patientContact.setFullName( request.fullName() );
        patientContact.setRelationship( request.relationship() );
        patientContact.setMobile( request.mobile() );
        patientContact.setEmail( request.email() );
        patientContact.setAddress( request.address() );
        if ( request.legalGuardian() != null ) {
            patientContact.setLegalGuardian( request.legalGuardian() );
        }
        if ( request.primaryContact() != null ) {
            patientContact.setPrimaryContact( request.primaryContact() );
        }

        return patientContact;
    }

    @Override
    public void update(PatientContactRequest request, PatientContact entity) {
        if ( request == null ) {
            return;
        }

        entity.setContactType( request.contactType() );
        entity.setFullName( request.fullName() );
        entity.setRelationship( request.relationship() );
        entity.setMobile( request.mobile() );
        entity.setEmail( request.email() );
        entity.setAddress( request.address() );
        if ( request.legalGuardian() != null ) {
            entity.setLegalGuardian( request.legalGuardian() );
        }
        if ( request.primaryContact() != null ) {
            entity.setPrimaryContact( request.primaryContact() );
        }
    }

    private UUID entityPatientId(PatientContact patientContact) {
        Patient patient = patientContact.getPatient();
        if ( patient == null ) {
            return null;
        }
        return patient.getId();
    }
}
