package com.tattvamedha.moms.tenant.dto.response;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import java.time.Instant; import java.util.UUID;
public record TenantStatusHistoryResponse(UUID id, TenantStatus fromStatus, TenantStatus toStatus,
 String reason, UUID changedBy, Instant changedAt) {}