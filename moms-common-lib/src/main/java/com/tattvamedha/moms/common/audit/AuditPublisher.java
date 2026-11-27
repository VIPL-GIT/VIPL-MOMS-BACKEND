package com.tattvamedha.moms.common.audit;

import com.tattvamedha.moms.common.outbox.OutboxService;
import com.tattvamedha.moms.common.outbox.OutboxService.OutboxMessage;
import com.tattvamedha.moms.common.security.ActorResolver;
import com.tattvamedha.moms.common.security.CurrentActor;
import com.tattvamedha.moms.common.web.TraceContext;
import java.time.Instant;
import java.util.UUID;

/**
 * Records security, clinical-access and data-change events in audit-service through the outbox, so an audit
 * record is guaranteed to exist for every committed change (and never for a rolled-back one).
 *
 * <p>Descriptions must never contain clinical content or identifiers beyond record IDs.
 */
public class AuditPublisher {

    private final OutboxService outbox;
    private final String serviceName;

    public AuditPublisher(OutboxService outbox, String serviceName) {
        this.outbox = outbox;
        this.serviceName = serviceName;
    }

    public void record(UUID tenantId, UUID hospitalId, AuditCategory category, String action, String entityType,
                       UUID entityId, UUID patientId, String description) {
        CurrentActor actor = ActorResolver.currentOptional().orElse(null);
        AuditEvent event = new AuditEvent(
                UUID.randomUUID(), serviceName, category.name(), action, entityType, entityId, patientId,
                actor == null ? null : actor.userId(),
                actor == null ? "system" : ActorResolver.currentDisplayName(),
                description, TraceContext.currentTraceId(), Instant.now());
        outbox.enqueue(new OutboxMessage("AUDIT_" + category.name(), entityType, entityId, "audit-service",
                "/api/v1/audit/internal/events", tenantId, hospitalId, "audit:" + event.eventId(), event));
    }

    public enum AuditCategory { SECURITY, DATA_CHANGE, CLINICAL_ACCESS, CLINICAL_ACTION, FINANCIAL, EXPORT, SYSTEM }

    public record AuditEvent(UUID eventId, String sourceService, String category, String action, String entityType,
                             UUID entityId, UUID patientId, UUID actorId, String actorName, String description,
                             String traceId, Instant occurredAt) {
    }
}
