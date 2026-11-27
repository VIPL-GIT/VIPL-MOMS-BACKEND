package com.tattvamedha.moms.tenant.dto.request;
import com.tattvamedha.moms.tenant.entity.enums.ContactType;
import jakarta.validation.constraints.*;
public record TenantContactRequest(
 @NotNull ContactType contactType, @NotBlank @Size(max=150) String contactName,
 @Size(max=120) String designation, @Email @Size(max=200) String email,
 @Size(max=30) String mobile, @Size(max=30) String alternateMobile,
 boolean primaryContact) {}
