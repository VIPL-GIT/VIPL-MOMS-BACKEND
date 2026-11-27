package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.PrescriptionResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.Prescription;
import com.tattvamedha.moms.treatment.entity.enums.PrescriptionStatus;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:07:48+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class PrescriptionMapperImpl implements PrescriptionMapper {

    @Override
    public PrescriptionResponse toResponse(Prescription entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String prescriptionNumber = null;
        UUID patientId = null;
        String patientName = null;
        String patientUhid = null;
        UUID prescriberId = null;
        String prescriberName = null;
        PrescriptionStatus status = null;
        Instant issuedAt = null;
        String notes = null;
        String allergyOverrideReason = null;
        String cancellationReason = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        prescriptionNumber = entity.getPrescriptionNumber();
        patientId = entity.getPatientId();
        patientName = entity.getPatientName();
        patientUhid = entity.getPatientUhid();
        prescriberId = entity.getPrescriberId();
        prescriberName = entity.getPrescriberName();
        status = entity.getStatus();
        issuedAt = entity.getIssuedAt();
        notes = entity.getNotes();
        allergyOverrideReason = entity.getAllergyOverrideReason();
        cancellationReason = entity.getCancellationReason();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        PrescriptionResponse prescriptionResponse = new PrescriptionResponse( id, tenantId, hospitalId, prescriptionNumber, encounterId, patientId, patientName, patientUhid, prescriberId, prescriberName, status, issuedAt, notes, allergyOverrideReason, cancellationReason, createdAt, updatedAt, version );

        return prescriptionResponse;
    }

    private UUID entityEncounterId(Prescription prescription) {
        Encounter encounter = prescription.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
