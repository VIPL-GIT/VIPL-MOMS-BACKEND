package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.request.PatientAllergyRequest;
import com.tattvamedha.moms.records.dto.response.PatientAllergyResponse;
import com.tattvamedha.moms.records.entity.PatientAllergy;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;
import com.tattvamedha.moms.records.entity.enums.Verification;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:38:45+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class PatientAllergyMapperImpl implements PatientAllergyMapper {

    @Override
    public PatientAllergyResponse toResponse(PatientAllergy entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID patientId = null;
        String allergen = null;
        AllergyCategory category = null;
        UUID medicineId = null;
        String reaction = null;
        Severity severity = null;
        Verification verification = null;
        LocalDate onsetDate = null;
        String notes = null;
        UUID recordedHospitalId = null;
        RecordStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        patientId = entity.getPatientId();
        allergen = entity.getAllergen();
        category = entity.getCategory();
        medicineId = entity.getMedicineId();
        reaction = entity.getReaction();
        severity = entity.getSeverity();
        verification = entity.getVerification();
        onsetDate = entity.getOnsetDate();
        notes = entity.getNotes();
        recordedHospitalId = entity.getRecordedHospitalId();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PatientAllergyResponse patientAllergyResponse = new PatientAllergyResponse( id, tenantId, patientId, allergen, category, medicineId, reaction, severity, verification, onsetDate, notes, recordedHospitalId, status, createdAt, updatedAt, version );

        return patientAllergyResponse;
    }

    @Override
    public PatientAllergy toEntity(PatientAllergyRequest request) {
        if ( request == null ) {
            return null;
        }

        PatientAllergy patientAllergy = new PatientAllergy();

        patientAllergy.setPatientId( request.patientId() );
        patientAllergy.setAllergen( request.allergen() );
        patientAllergy.setCategory( request.category() );
        patientAllergy.setMedicineId( request.medicineId() );
        patientAllergy.setReaction( request.reaction() );
        patientAllergy.setSeverity( request.severity() );
        patientAllergy.setVerification( request.verification() );
        patientAllergy.setOnsetDate( request.onsetDate() );
        patientAllergy.setNotes( request.notes() );

        return patientAllergy;
    }

    @Override
    public void update(PatientAllergyRequest request, PatientAllergy entity) {
        if ( request == null ) {
            return;
        }

        entity.setAllergen( request.allergen() );
        entity.setCategory( request.category() );
        entity.setMedicineId( request.medicineId() );
        entity.setReaction( request.reaction() );
        entity.setSeverity( request.severity() );
        entity.setVerification( request.verification() );
        entity.setOnsetDate( request.onsetDate() );
        entity.setNotes( request.notes() );
    }
}
