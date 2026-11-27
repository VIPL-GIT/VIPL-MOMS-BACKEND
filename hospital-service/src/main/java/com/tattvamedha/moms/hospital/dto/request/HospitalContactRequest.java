package com.tattvamedha.moms.hospital.dto.request;
import jakarta.validation.constraints.*;
public record HospitalContactRequest(@NotBlank @Size(max=40)String contactType,@NotBlank @Size(max=150)String contactName,
 @Size(max=120)String designation,@Email @Size(max=200)String email,@Size(max=30)String mobile,
 @Size(max=30)String alternateMobile,boolean primaryContact){}