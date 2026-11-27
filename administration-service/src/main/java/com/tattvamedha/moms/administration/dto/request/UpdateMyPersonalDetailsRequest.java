package com.tattvamedha.moms.administration.dto.request;

import com.tattvamedha.moms.administration.entity.enums.BloodGroup;
import com.tattvamedha.moms.administration.entity.enums.Gender;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record UpdateMyPersonalDetailsRequest(
        @NotBlank @Size(max = 100) String firstName,
        @Size(max = 100) String middleName,
        @NotBlank @Size(max = 100) String lastName,
        @Past LocalDate dateOfBirth,
        Gender gender,
        BloodGroup bloodGroup) { }
