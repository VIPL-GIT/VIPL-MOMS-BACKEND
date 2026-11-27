package com.tattvamedha.moms.tenant.dto.response;
import com.tattvamedha.moms.tenant.entity.enums.ContactType;
import java.util.UUID;
public record TenantContactResponse(UUID id, ContactType contactType, String contactName,
 String designation, String email, String mobile, String alternateMobile,
 boolean primaryContact, boolean active) {}