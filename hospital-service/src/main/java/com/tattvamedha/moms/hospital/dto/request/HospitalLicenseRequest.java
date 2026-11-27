package com.tattvamedha.moms.hospital.dto.request;
import jakarta.validation.constraints.*;import java.time.LocalDate;
public record HospitalLicenseRequest(@NotBlank @Size(max=100)String licenseType,@NotBlank @Size(max=150)String licenseNumber,
 @NotBlank @Size(max=200)String issuingAuthority,LocalDate issuedOn,LocalDate validUntil,@Size(max=1000)String documentUrl,boolean verified){}