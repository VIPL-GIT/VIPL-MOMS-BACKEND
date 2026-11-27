package com.tattvamedha.moms.tenant.dto.request;
import jakarta.validation.constraints.*;
public record TenantBrandingRequest(
 @Size(max=150) String applicationName, @Size(max=1000) String logoUrl,
 @Size(max=1000) String faviconUrl, @Pattern(regexp="^$|^#[0-9A-Fa-f]{6}$") String primaryColor,
 @Pattern(regexp="^$|^#[0-9A-Fa-f]{6}$") String secondaryColor,
 @Email @Size(max=200) String supportEmail, @Size(max=30) String supportMobile) {}
