package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.request.PatientRequest;
import com.tattvamedha.moms.consumer.dto.response.PatientResponse;
import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.enums.BloodGroup;
import com.tattvamedha.moms.consumer.entity.enums.Gender;
import com.tattvamedha.moms.consumer.entity.enums.IdentityDocumentType;
import com.tattvamedha.moms.consumer.entity.enums.MaritalStatus;
import com.tattvamedha.moms.consumer.entity.enums.PatientStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:12+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PatientMapperImpl implements PatientMapper {

    @Override
    public PatientResponse toResponse(Patient entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        String uhid = null;
        String firstName = null;
        String middleName = null;
        String lastName = null;
        Gender gender = null;
        LocalDate dateOfBirth = null;
        boolean dateOfBirthEstimated = false;
        BloodGroup bloodGroup = null;
        MaritalStatus maritalStatus = null;
        String mobile = null;
        String alternateMobile = null;
        String email = null;
        String abhaNumber = null;
        String abhaAddress = null;
        IdentityDocumentType identityDocumentType = null;
        String identityDocumentLast4 = null;
        String addressLine1 = null;
        String addressLine2 = null;
        String city = null;
        String district = null;
        String state = null;
        String postalCode = null;
        String country = null;
        String preferredLanguage = null;
        String occupation = null;
        boolean confidential = false;
        PatientStatus status = null;
        UUID mergedIntoPatientId = null;
        Instant deceasedAt = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        UUID photoFileId = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        uhid = entity.getUhid();
        firstName = entity.getFirstName();
        middleName = entity.getMiddleName();
        lastName = entity.getLastName();
        gender = entity.getGender();
        dateOfBirth = entity.getDateOfBirth();
        dateOfBirthEstimated = entity.isDateOfBirthEstimated();
        bloodGroup = entity.getBloodGroup();
        maritalStatus = entity.getMaritalStatus();
        mobile = entity.getMobile();
        alternateMobile = entity.getAlternateMobile();
        email = entity.getEmail();
        abhaNumber = entity.getAbhaNumber();
        abhaAddress = entity.getAbhaAddress();
        identityDocumentType = entity.getIdentityDocumentType();
        identityDocumentLast4 = entity.getIdentityDocumentLast4();
        addressLine1 = entity.getAddressLine1();
        addressLine2 = entity.getAddressLine2();
        city = entity.getCity();
        district = entity.getDistrict();
        state = entity.getState();
        postalCode = entity.getPostalCode();
        country = entity.getCountry();
        preferredLanguage = entity.getPreferredLanguage();
        occupation = entity.getOccupation();
        confidential = entity.isConfidential();
        status = entity.getStatus();
        mergedIntoPatientId = entity.getMergedIntoPatientId();
        deceasedAt = entity.getDeceasedAt();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        photoFileId = entity.getPhotoFileId();
        version = entity.getVersion();

        PatientResponse patientResponse = new PatientResponse( id, tenantId, uhid, firstName, middleName, lastName, gender, dateOfBirth, dateOfBirthEstimated, bloodGroup, maritalStatus, mobile, alternateMobile, email, abhaNumber, abhaAddress, identityDocumentType, identityDocumentLast4, addressLine1, addressLine2, city, district, state, postalCode, country, preferredLanguage, occupation, confidential, status, mergedIntoPatientId, deceasedAt, createdAt, updatedAt, photoFileId, version );

        return patientResponse;
    }

    @Override
    public Patient toEntity(PatientRequest request) {
        if ( request == null ) {
            return null;
        }

        Patient patient = new Patient();

        patient.setFirstName( request.firstName() );
        patient.setMiddleName( request.middleName() );
        patient.setLastName( request.lastName() );
        patient.setGender( request.gender() );
        patient.setDateOfBirth( request.dateOfBirth() );
        if ( request.dateOfBirthEstimated() != null ) {
            patient.setDateOfBirthEstimated( request.dateOfBirthEstimated() );
        }
        patient.setBloodGroup( request.bloodGroup() );
        patient.setMaritalStatus( request.maritalStatus() );
        patient.setMobile( request.mobile() );
        patient.setAlternateMobile( request.alternateMobile() );
        patient.setEmail( request.email() );
        patient.setAbhaNumber( request.abhaNumber() );
        patient.setAbhaAddress( request.abhaAddress() );
        patient.setIdentityDocumentType( request.identityDocumentType() );
        patient.setIdentityDocumentLast4( request.identityDocumentLast4() );
        patient.setAddressLine1( request.addressLine1() );
        patient.setAddressLine2( request.addressLine2() );
        patient.setCity( request.city() );
        patient.setDistrict( request.district() );
        patient.setState( request.state() );
        patient.setPostalCode( request.postalCode() );
        patient.setCountry( request.country() );
        patient.setPreferredLanguage( request.preferredLanguage() );
        patient.setOccupation( request.occupation() );
        if ( request.confidential() != null ) {
            patient.setConfidential( request.confidential() );
        }

        return patient;
    }

    @Override
    public void update(PatientRequest request, Patient entity) {
        if ( request == null ) {
            return;
        }

        entity.setFirstName( request.firstName() );
        entity.setMiddleName( request.middleName() );
        entity.setLastName( request.lastName() );
        entity.setGender( request.gender() );
        entity.setDateOfBirth( request.dateOfBirth() );
        if ( request.dateOfBirthEstimated() != null ) {
            entity.setDateOfBirthEstimated( request.dateOfBirthEstimated() );
        }
        entity.setBloodGroup( request.bloodGroup() );
        entity.setMaritalStatus( request.maritalStatus() );
        entity.setMobile( request.mobile() );
        entity.setAlternateMobile( request.alternateMobile() );
        entity.setEmail( request.email() );
        entity.setAbhaNumber( request.abhaNumber() );
        entity.setAbhaAddress( request.abhaAddress() );
        entity.setIdentityDocumentType( request.identityDocumentType() );
        entity.setIdentityDocumentLast4( request.identityDocumentLast4() );
        entity.setAddressLine1( request.addressLine1() );
        entity.setAddressLine2( request.addressLine2() );
        entity.setCity( request.city() );
        entity.setDistrict( request.district() );
        entity.setState( request.state() );
        entity.setPostalCode( request.postalCode() );
        entity.setCountry( request.country() );
        entity.setPreferredLanguage( request.preferredLanguage() );
        entity.setOccupation( request.occupation() );
        if ( request.confidential() != null ) {
            entity.setConfidential( request.confidential() );
        }
    }
}
