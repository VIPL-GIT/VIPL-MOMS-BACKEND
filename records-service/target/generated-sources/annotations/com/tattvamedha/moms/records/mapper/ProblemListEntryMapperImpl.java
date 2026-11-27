package com.tattvamedha.moms.records.mapper;

import com.tattvamedha.moms.records.dto.request.ProblemListEntryRequest;
import com.tattvamedha.moms.records.dto.response.ProblemListEntryResponse;
import com.tattvamedha.moms.records.entity.ProblemListEntry;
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
public class ProblemListEntryMapperImpl implements ProblemListEntryMapper {

    @Override
    public ProblemListEntryResponse toResponse(ProblemListEntry entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID patientId = null;
        String icd10Code = null;
        String description = null;
        LocalDate onsetDate = null;
        LocalDate resolvedDate = null;
        String notes = null;
        RecordStatus status = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        patientId = entity.getPatientId();
        icd10Code = entity.getIcd10Code();
        description = entity.getDescription();
        onsetDate = entity.getOnsetDate();
        resolvedDate = entity.getResolvedDate();
        notes = entity.getNotes();
        status = entity.getStatus();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        ProblemListEntryResponse problemListEntryResponse = new ProblemListEntryResponse( id, tenantId, patientId, icd10Code, description, onsetDate, resolvedDate, notes, status, createdAt, updatedAt, version );

        return problemListEntryResponse;
    }

    @Override
    public ProblemListEntry toEntity(ProblemListEntryRequest request) {
        if ( request == null ) {
            return null;
        }

        ProblemListEntry problemListEntry = new ProblemListEntry();

        problemListEntry.setPatientId( request.patientId() );
        problemListEntry.setIcd10Code( request.icd10Code() );
        problemListEntry.setDescription( request.description() );
        problemListEntry.setOnsetDate( request.onsetDate() );
        problemListEntry.setResolvedDate( request.resolvedDate() );
        problemListEntry.setNotes( request.notes() );

        return problemListEntry;
    }

    @Override
    public void update(ProblemListEntryRequest request, ProblemListEntry entity) {
        if ( request == null ) {
            return;
        }

        entity.setIcd10Code( request.icd10Code() );
        entity.setDescription( request.description() );
        entity.setOnsetDate( request.onsetDate() );
        entity.setResolvedDate( request.resolvedDate() );
        entity.setNotes( request.notes() );
    }
}
