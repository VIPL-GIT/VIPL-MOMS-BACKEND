package com.tattvamedha.moms.hospital.dto.request;
import com.tattvamedha.moms.hospital.entity.enums.HospitalType;import jakarta.validation.constraints.*;import java.time.LocalDate;import java.util.UUID;
public record CreateHospitalRequest(@NotNull UUID tenantId,@NotBlank @Size(max=50)String hospitalCode,
 @NotBlank @Size(max=200)String hospitalName,@Size(max=250)String legalName,@NotNull HospitalType hospitalType,
 @Size(max=100)String registrationNumber,@Size(max=100)String taxNumber,@Email @Size(max=200)String email,
 @Size(max=30)String mobile,@Size(max=300)String website,@NotBlank @Size(max=80)String timezone,LocalDate openedOn){}