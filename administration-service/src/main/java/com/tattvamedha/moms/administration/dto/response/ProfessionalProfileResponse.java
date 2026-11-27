package com.tattvamedha.moms.administration.dto.response;
import com.tattvamedha.moms.administration.entity.enums.StaffType; import java.time.*; import java.util.UUID;
public record ProfessionalProfileResponse(UUID id,StaffType professionType,String primarySpecialty,String secondarySpecialty,String registrationCouncil,String registrationNumber,String registrationRegion,LocalDate registrationValidFrom,LocalDate registrationValidUntil,boolean prescribingAuthority,String clinicalPrivileges,boolean verified,Instant verifiedAt,UUID verifiedBy,Instant updatedAt) {}
