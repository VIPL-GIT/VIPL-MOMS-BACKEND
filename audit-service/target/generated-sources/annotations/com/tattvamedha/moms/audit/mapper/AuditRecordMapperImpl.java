package com.tattvamedha.moms.audit.mapper;

import com.tattvamedha.moms.audit.dto.response.AuditRecordResponse;
import com.tattvamedha.moms.audit.entity.AuditRecord;
import com.tattvamedha.moms.audit.entity.enums.AuditCategory;
import java.time.Instant;
import java.util.UUID;
import javax.annotation.processing.Generated;
import org.springframework.stereotype.Component;

@Generated(
    value = "org.mapstruct.ap.MappingProcessor",
    date = "2026-11-27T10:39:32+0530",
    comments = "version: 1.6.3, compiler: javac, environment: Java 17.0.12 (Oracle Corporation)"
)
@Component
public class AuditRecordMapperImpl implements AuditRecordMapper {

    @Override
    public AuditRecordResponse toResponse(AuditRecord entity) {
        if ( entity == null ) {
            return null;
        }

        UUID id = null;
        UUID tenantId = null;
        UUID hospitalId = null;
        UUID eventId = null;
        String sourceService = null;
        AuditCategory category = null;
        String action = null;
        String entityType = null;
        UUID entityId = null;
        UUID patientId = null;
        UUID actorId = null;
        String actorName = null;
        String description = null;
        String traceId = null;
        Instant occurredAt = null;
        Instant createdAt = null;
        Instant updatedAt = null;
        long version = 0L;

        id = entity.getId();
        tenantId = entity.getTenantId();
        hospitalId = entity.getHospitalId();
        eventId = entity.getEventId();
        sourceService = entity.getSourceService();
        category = entity.getCategory();
        action = entity.getAction();
        entityType = entity.getEntityType();
        entityId = entity.getEntityId();
        patientId = entity.getPatientId();
        actorId = entity.getActorId();
        actorName = entity.getActorName();
        description = entity.getDescription();
        traceId = entity.getTraceId();
        occurredAt = entity.getOccurredAt();
        createdAt = entity.getCreatedAt();
        updatedAt = entity.getUpdatedAt();
        version = entity.getVersion();

        AuditRecordResponse auditRecordResponse = new AuditRecordResponse( id, tenantId, hospitalId, eventId, sourceService, category, action, entityType, entityId, patientId, actorId, actorName, description, traceId, occurredAt, createdAt, updatedAt, version );

        return auditRecordResponse;
    }
}
