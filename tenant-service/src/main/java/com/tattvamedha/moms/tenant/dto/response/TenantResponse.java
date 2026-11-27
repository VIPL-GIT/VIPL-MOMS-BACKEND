package com.tattvamedha.moms.tenant.dto.response;
import com.tattvamedha.moms.tenant.entity.enums.TenantStatus;
import java.time.Instant;
import java.util.UUID;
public record TenantResponse(UUID id, String tenantCode, String tenantName, String legalName,
 String registrationNumber, String taxNumber, String email, String mobile, String website,
 String logoUrl, String timezone, String currency, TenantStatus status,
 Instant activatedAt, Instant suspendedAt, Instant createdAt, Instant updatedAt, UUID logoFileId) {}
