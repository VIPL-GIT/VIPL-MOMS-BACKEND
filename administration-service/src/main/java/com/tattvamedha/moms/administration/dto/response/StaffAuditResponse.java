package com.tattvamedha.moms.administration.dto.response;
import java.time.Instant; import java.util.UUID;
public record StaffAuditResponse(UUID id,UUID actorId,String action,String entityType,UUID entityId,String description,String correlationId,Instant createdAt) {}
