package com.tattvamedha.moms.administration.dto.request;
import jakarta.validation.constraints.*;
public record EmergencyContactRequest(@NotBlank @Size(max=180) String contactName,@NotBlank @Size(max=80) String relationship,@NotBlank @Size(max=30) String mobile,@Size(max=30) String alternateMobile,boolean primaryContact) {}
