package com.tattvamedha.moms.hospital.dto.request;
import jakarta.validation.constraints.*;
public record HospitalAddressRequest(@NotBlank @Size(max=250)String addressLine1,@Size(max=250)String addressLine2,
 @NotBlank @Size(max=100)String city,@Size(max=100)String district,@NotBlank @Size(max=100)String state,
 @NotBlank @Size(max=100)String country,@NotBlank @Size(max=20)String postalCode,
 @DecimalMin("-90.0")@DecimalMax("90.0")Double latitude,@DecimalMin("-180.0")@DecimalMax("180.0")Double longitude,
 boolean primaryAddress){}