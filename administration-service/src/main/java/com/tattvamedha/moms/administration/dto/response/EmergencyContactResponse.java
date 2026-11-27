package com.tattvamedha.moms.administration.dto.response;
import java.time.Instant; import java.util.UUID;
public record EmergencyContactResponse(UUID id,String contactName,String relationship,String mobile,String alternateMobile,boolean primaryContact,Instant createdAt) {}
