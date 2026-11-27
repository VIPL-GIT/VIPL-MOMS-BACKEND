package com.tattvamedha.moms.hospital.dto.request;
import com.tattvamedha.moms.hospital.entity.enums.HospitalStatus;import jakarta.validation.constraints.*;
public record ChangeHospitalStatusRequest(@NotNull HospitalStatus status,@NotBlank @Size(max=500)String reason){}