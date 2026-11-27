package com.tattvamedha.moms.administration.dto.request;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import jakarta.validation.constraints.*; import java.time.LocalDate;
public record ProfessionalProfileRequest(@NotNull StaffType professionType,@Size(max=180) String primarySpecialty,@Size(max=180) String secondarySpecialty,@Size(max=180) String registrationCouncil,@Size(max=120) String registrationNumber,@Size(max=120) String registrationRegion,LocalDate registrationValidFrom,LocalDate registrationValidUntil,boolean prescribingAuthority,@Size(max=2000) String clinicalPrivileges,boolean verified) {}
