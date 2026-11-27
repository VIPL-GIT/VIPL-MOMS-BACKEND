package com.tattvamedha.moms.tenant.dto.response;
import java.time.Instant; import java.util.UUID;
public record TenantAuditResponse(UUID id, UUID actorId, String action, String entityType,
 UUID entityId, String description, String correlationId, Instant createdAt) {}