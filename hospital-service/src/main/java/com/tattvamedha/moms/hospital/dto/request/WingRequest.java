package com.tattvamedha.moms.hospital.dto.request;import jakarta.validation.constraints.*;
public record WingRequest(@NotBlank @Size(max=50)String code,@NotBlank @Size(max=150)String name){}