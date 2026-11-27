package com.tattvamedha.moms.tenant.dto.response;
import com.tattvamedha.moms.tenant.entity.enums.AddressType;
import java.util.UUID;
public record TenantAddressResponse(UUID id, AddressType addressType, String addressLine1,
 String addressLine2, String city, String district, String state, String country,
 String postalCode, boolean primaryAddress, boolean active) {}