package com.tattvamedha.moms.tenant.dto.response;
import java.util.UUID;
public record TenantConfigurationResponse(UUID id, String configKey, String configValue,
 String valueType, String description, boolean encrypted) {}