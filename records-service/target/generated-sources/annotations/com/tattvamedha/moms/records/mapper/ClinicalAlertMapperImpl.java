package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.request.ClinicalAlertRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalAlertResponse;
import com.tattvamedha.moms.records.entity.ClinicalAlert;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import com.tattvamedha.moms.records.entity.enums.Severity;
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
public class ClinicalAlertMapperImpl implements ClinicalAlertMapper {

    @Override
    public ClinicalAlertResponse toResponse(ClinicalAlert entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID patientId = null;
        AlertType alertType = null;
        String message = null;
        Severity severity = null;
        LocalDate validUntil = null;
        RecordStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        patientId = entity.getPatientId();
        alertType = entity.getAlertType();
        message = entity.getMessage();
        severity = entity.getSeverity();
        validUntil = entity.getValidUntil();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ClinicalAlertResponse clinicalAlertResponse = new ClinicalAlertResponse( id, tenantId, patientId, alertType, message, severity, validUntil, status, createdAt, updatedAt, version );

        return clinicalAlertResponse;
    }

    @Override
    public ClinicalAlert toEntity(ClinicalAlertRequest request) {
        if ( request == null ) {
            return null;
        }

        ClinicalAlert clinicalAlert = new ClinicalAlert();

        clinicalAlert.setPatientId( request.patientId() );
        clinicalAlert.setAlertType( request.alertType() );
        clinicalAlert.setMessage( request.message() );
        clinicalAlert.setSeverity( request.severity() );
        clinicalAlert.setValidUntil( request.validUntil() );

        return clinicalAlert;
    }

    @Override
    public void update(ClinicalAlertRequest request, ClinicalAlert entity) {
        if ( request == null ) {
            return;
        }

        entity.setAlertType( request.alertType() );
        entity.setMessage( request.message() );
        entity.setSeverity( request.severity() );
        entity.setValidUntil( request.validUntil() );
    }
}
