package com.tattvamedha.moms.hospital.dto.request;
import jakarta.validation.constraints.*;import java.time.LocalDate;
public record HospitalAccreditationRequest(@NotBlank @Size(max=200)String accreditationBody,@NotBlank @Size(max=150)String certificateNumber,
 LocalDate validFrom,LocalDate validUntil,@Size(max=1000)String documentUrl){}