package com.tattvamedha.moms.administration.dto.request;
import jakarta.validation.constraints.*;
public record QualificationRequest(@NotBlank @Size(max=80) String qualificationType,@NotBlank @Size(max=180) String degreeName,@Size(max=180) String fieldOfStudy,@NotBlank @Size(max=220) String institutionName,@Size(max=220) String universityName,@Size(max=120) String country,@Min(1900) @Max(2200) Integer completedYear,@Size(max=120) String certificateNumber,boolean verified) {}
