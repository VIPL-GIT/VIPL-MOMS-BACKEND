package com.tattvamedha.moms.consumer.mapper;

import com.tattvamedha.moms.consumer.dto.request.PatientConsentRequest;
import com.tattvamedha.moms.consumer.dto.response.PatientConsentResponse;
import com.tattvamedha.moms.consumer.entity.Patient;
import com.tattvamedha.moms.consumer.entity.PatientConsent;
import com.tattvamedha.moms.consumer.entity.enums.ConsentStatus;
import com.tattvamedha.moms.consumer.entity.enums.ConsentType;
import com.tattvamedha.moms.consumer.entity.enums.Relationship;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:35:14+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PatientConsentMapperImpl implements PatientConsentMapper {

    @Override
    public PatientConsentResponse toResponse(PatientConsent entity) {
        if ( entity == null ) {
            return null;
        }

        UUID patientId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID recordedHospitalId = null;
        ConsentType consentType = null;
        ConsentStatus status = null;
        String grantedByName = null;
        Relationship grantedByRelationship = null;
        String purpose = null;
        Instant grantedAt = null;
        LocalDate validUntil = null;
        Instant withdrawnAt = null;
        String withdrawalReason = null;
        String documentReference = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        patientId = entityPatientId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        recordedHospitalId = entity.getRecordedHospitalId();
        consentType = entity.getConsentType();
        status = entity.getStatus();
        grantedByName = entity.getGrantedByName();
        grantedByRelationship = entity.getGrantedByRelationship();
        purpose = entity.getPurpose();
        grantedAt = entity.getGrantedAt();
        validUntil = entity.getValidUntil();
        withdrawnAt = entity.getWithdrawnAt();
        withdrawalReason = entity.getWithdrawalReason();
        documentReference = entity.getDocumentReference();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PatientConsentResponse patientConsentResponse = new PatientConsentResponse( id, tenantId, patientId, recordedHospitalId, consentType, status, grantedByName, grantedByRelationship, purpose, grantedAt, validUntil, withdrawnAt, withdrawalReason, documentReference, createdAt, updatedAt, version );

        return patientConsentResponse;
    }

    @Override
    public PatientConsent toEntity(PatientConsentRequest request) {
        if ( request == null ) {
            return null;
        }

        PatientConsent patientConsent = new PatientConsent();

        patientConsent.setConsentType( request.consentType() );
        patientConsent.setGrantedByName( request.grantedByName() );
        patientConsent.setGrantedByRelationship( request.grantedByRelationship() );
        patientConsent.setPurpose( request.purpose() );
        patientConsent.setValidUntil( request.validUntil() );
        patientConsent.setDocumentReference( request.documentReference() );

        return patientConsent;
    }

    @Override
    public void update(PatientConsentRequest request, PatientConsent entity) {
        if ( request == null ) {
            return;
        }

        entity.setGrantedByName( request.grantedByName() );
        entity.setGrantedByRelationship( request.grantedByRelationship() );
        entity.setPurpose( request.purpose() );
        entity.setValidUntil( request.validUntil() );
        entity.setDocumentReference( request.documentReference() );
    }

    private UUID entityPatientId(PatientConsent patientConsent) {
        Patient patient = patientConsent.getPatient();
        if ( patient == null ) {
            return null;
        }
        return patient.getId();
    }
}
