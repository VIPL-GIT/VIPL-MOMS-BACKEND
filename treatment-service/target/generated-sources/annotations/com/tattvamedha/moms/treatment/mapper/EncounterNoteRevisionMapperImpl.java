package com.tattvamedha.moms.treatment.mapper;

import com.tattvamedha.moms.treatment.dto.response.EncounterNoteRevisionResponse;
import com.tattvamedha.moms.treatment.entity.Encounter;
import com.tattvamedha.moms.treatment.entity.EncounterNoteRevision;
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
public class EncounterNoteRevisionMapperImpl implements EncounterNoteRevisionMapper {

    @Override
    public EncounterNoteRevisionResponse toResponse(EncounterNoteRevision entity) {
        if ( entity == null ) {
            return null;
        }

        UUID encounterId = null;
        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        String fieldName = null;
        String previousText = null;
        String newText = null;
        boolean amendment = false;
        String reason = null;
        UUID revisedBy = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        encounterId = entityEncounterId( entity );
        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        fieldName = entity.getFieldName();
        previousText = entity.getPreviousText();
        newText = entity.getNewText();
        amendment = entity.isAmendment();
        reason = entity.getReason();
        revisedBy = entity.getRevisedBy();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        EncounterNoteRevisionResponse encounterNoteRevisionResponse = new EncounterNoteRevisionResponse( id, tenantId, hospitalId, encounterId, fieldName, previousText, newText, amendment, reason, revisedBy, createdAt, updatedAt, version );

        return encounterNoteRevisionResponse;
    }

    private UUID entityEncounterId(EncounterNoteRevision encounterNoteRevision) {
        Encounter encounter = encounterNoteRevision.getEncounter();
        if ( encounter == null ) {
            return null;
        }
        return encounter.getId();
    }
}
