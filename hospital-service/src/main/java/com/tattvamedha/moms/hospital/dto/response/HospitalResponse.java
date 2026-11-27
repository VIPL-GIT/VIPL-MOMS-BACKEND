package com.tattvamedha.moms.hospital.dto.response;
import com.tattvamedha.moms.hospital.entity.enums.*;import java.time.*;import java.util.UUID;
public record HospitalResponse(UUID id,UUID tenantId,String hospitalCode,String hospitalName,String legalName,
 HospitalType hospitalType,String registrationNumber,String taxNumber,String email,String mobile,String website,
 String timezone,HospitalStatus status,LocalDate openedOn,Instant activatedAt,Instant suspendedAt,Instant createdAt,Instant updatedAt,UUID logoFileId){}
