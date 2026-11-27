package com.tattvamedha.moms.tenant.dto.request;
import jakarta.validation.constraints.*;
public record CreateTenantRequest(
 @NotBlank @Size(max=50) String tenantCode,
 @NotBlank @Size(max=200) String tenantName,
 @NotBlank @Size(max=250) String legalName,
 @Size(max=100) String registrationNumber,
 @Size(max=100) String taxNumber,
 @Email @Size(max=200) String email,
 @Size(max=30) String mobile,
 @Size(max=300) String website,
 @Size(max=1000) String logoUrl,
 @Size(max=80) String timezone,
 @Size(max=10) String currency) {}
