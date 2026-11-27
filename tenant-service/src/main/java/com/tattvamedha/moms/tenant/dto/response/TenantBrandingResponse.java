package com.tattvamedha.moms.tenant.dto.response;
import java.util.UUID;
public record TenantBrandingResponse(UUID id, String applicationName, String logoUrl,
 String faviconUrl, String primaryColor, String secondaryColor,
 String supportEmail, String supportMobile) {}