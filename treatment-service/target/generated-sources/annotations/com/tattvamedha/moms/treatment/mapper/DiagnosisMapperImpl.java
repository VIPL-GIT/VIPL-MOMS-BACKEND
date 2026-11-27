package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.DiagnosisResponse;
import com.tattvamedha.moms.treatment.entity.Diagnosis;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisStatus;
import com.tattvamedha.moms.treatment.entity.enums.DiagnosisType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:07:49+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class DiagnosisMapperImpl implements DiagnosisMapper {

    @Override
    public DiagnosisResponse toResponse(Diagnosis entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID patientId = null;
        String icd10Code = null;
        String description = null;
        DiagnosisType diagnosisType = null;
        boolean primaryDiagnosis = false;
        DiagnosisStatus status = null;
        String notes = null;
        UUID supersedesId = null;
        String amendmentReason = null;
        UUID amendedBy = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        patientId = entity.getPatientId();
        icd10Code = entity.getIcd10Code();
        description = entity.getDescription();
        diagnosisType = entity.getDiagnosisType();
        primaryDiagnosis = entity.isPrimaryDiagnosis();
        status = entity.getStatus();
        notes = entity.getNotes();
        supersedesId = entity.getSupersedesId();
        amendmentReason = entity.getAmendmentReason();
        amendedBy = entity.getAmendedBy();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        DiagnosisResponse diagnosisResponse = new DiagnosisResponse( id, tenantId, hospitalId, encounterId, patientId, icd10Code, description, diagnosisType, primaryDiagnosis, status, notes, supersedesId, amendmentReason, amendedBy, createdAt, updatedAt, version );

        return diagnosisResponse;
    }

    private UUID entityEncounterId(Diagnosis diagnosis) {
        Encounter encounter = diagnosis.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
