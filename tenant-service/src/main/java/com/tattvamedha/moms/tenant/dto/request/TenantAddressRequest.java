package com.tattvamedha.moms.tenant.dto.request;
import com.tattvamedha.moms.tenant.entity.enums.AddressType;
import jakarta.validation.constraints.*;
public record TenantAddressRequest(
 @NotNull AddressType addressType, @NotBlank @Size(max=250) String addressLine1,
 @Size(max=250) String addressLine2, @NotBlank @Size(max=100) String city,
 @Size(max=100) String district, @NotBlank @Size(max=100) String state,
 @NotBlank @Size(max=100) String country, @NotBlank @Size(max=20) String postalCode,
 boolean primaryAddress) {}
