package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.request.ClinicalDocumentRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.entity.ClinicalDocument;
import com.tattvamedha.moms.records.entity.enums.DocumentSource;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:46+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class ClinicalDocumentMapperImpl implements ClinicalDocumentMapper {

    @Override
    public ClinicalDocumentResponse toResponse(ClinicalDocument entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID patientId = null;
        UUID encounterId = null;
        DocumentType documentType = null;
        DocumentSource source = null;
        String title = null;
        LocalDate documentDate = null;
        String externalFacility = null;
        String storageKey = null;
        String contentType = null;
        Long sizeBytes = null;
        String sha256 = null;
        Integer versionNumber = null;
        UUID supersedesId = null;
        boolean confidential = false;
        RecordStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        patientId = entity.getPatientId();
        encounterId = entity.getEncounterId();
        documentType = entity.getDocumentType();
        source = entity.getSource();
        title = entity.getTitle();
        documentDate = entity.getDocumentDate();
        externalFacility = entity.getExternalFacility();
        storageKey = entity.getStorageKey();
        contentType = entity.getContentType();
        sizeBytes = entity.getSizeBytes();
        sha256 = entity.getSha256();
        versionNumber = entity.getVersionNumber();
        supersedesId = entity.getSupersedesId();
        confidential = entity.isConfidential();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ClinicalDocumentResponse clinicalDocumentResponse = new ClinicalDocumentResponse( id, tenantId, hospitalId, patientId, encounterId, documentType, source, title, documentDate, externalFacility, storageKey, contentType, sizeBytes, sha256, versionNumber, supersedesId, confidential, status, createdAt, updatedAt, version );

        return clinicalDocumentResponse;
    }

    @Override
    public ClinicalDocument toEntity(ClinicalDocumentRequest request) {
        if ( request == null ) {
            return null;
        }

        ClinicalDocument clinicalDocument = new ClinicalDocument();

        clinicalDocument.setPatientId( request.patientId() );
        clinicalDocument.setEncounterId( request.encounterId() );
        clinicalDocument.setDocumentType( request.documentType() );
        clinicalDocument.setSource( request.source() );
        clinicalDocument.setTitle( request.title() );
        clinicalDocument.setDocumentDate( request.documentDate() );
        clinicalDocument.setExternalFacility( request.externalFacility() );
        clinicalDocument.setStorageKey( request.storageKey() );
        clinicalDocument.setContentType( request.contentType() );
        clinicalDocument.setSizeBytes( request.sizeBytes() );
        clinicalDocument.setSha256( request.sha256() );
        if ( request.confidential() != null ) {
            clinicalDocument.setConfidential( request.confidential() );
        }

        return clinicalDocument;
    }

    @Override
    public void update(ClinicalDocumentRequest request, ClinicalDocument entity) {
        if ( request == null ) {
            return;
        }

        entity.setEncounterId( request.encounterId() );
        entity.setDocumentType( request.documentType() );
        entity.setSource( request.source() );
        entity.setTitle( request.title() );
        entity.setDocumentDate( request.documentDate() );
        entity.setExternalFacility( request.externalFacility() );
        entity.setStorageKey( request.storageKey() );
        entity.setContentType( request.contentType() );
        entity.setSizeBytes( request.sizeBytes() );
        entity.setSha256( request.sha256() );
        if ( request.confidential() != null ) {
            entity.setConfidential( request.confidential() );
        }
    }
}
