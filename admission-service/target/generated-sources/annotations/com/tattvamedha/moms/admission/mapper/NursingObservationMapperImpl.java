package com.tattvamedha.moms.admission.mapper;

import com.tattvamedha.moms.admission.dto.response.NursingObservationResponse;
import com.tattvamedha.moms.admission.entity.Admission;
import com.tattvamedha.moms.admission.entity.NursingObservation;
import com.tattvamedha.moms.admission.entity.enums.ObservationType;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T11:03:13+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 21.0.9 (Oracle Corporation)"
)
@Component
public class NursingObservationMapperImpl implements NursingObservationMapper {

    @Override
    public NursingObservationResponse toResponse(NursingObservation entity) {
        if ( entity == null ) {
            return null;
        }

        UUID admissionId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        ObservationType observationType = null;
        Instant observedAt = null;
        String summary = null;
        String details = null;
        UUID recordedBy = null;
        String recordedByName = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        admissionId = entityAdmissionId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        observationType = entity.getObservationType();
        observedAt = entity.getObservedAt();
        summary = entity.getSummary();
        details = entity.getDetails();
        recordedBy = entity.getRecordedBy();
        recordedByName = entity.getRecordedByName();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        NursingObservationResponse nursingObservationResponse = new NursingObservationResponse( id, tenantId, hospitalId, admissionId, observationType, observedAt, summary, details, recordedBy, recordedByName, createdAt, updatedAt, version );

        return nursingObservationResponse;
    }

    private UUID entityAdmissionId(NursingObservation nursingObservation) {
        Admission admission = nursingObservation.getAdmission();
        if ( admission == null ) {
            return null;
        }
        return admission.getId();
    }
}
