package com.tattvamedha.moms.administration.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

public record UpdateMyContactDetailsRequest(
        @Email @Size(max = 200) String personalEmail,
        @Size(max = 30) String alternateMobile,
        @Size(max = 220) String addressLine1,
        @Size(max = 220) String addressLine2,
        @Size(max = 120) String city,
        @Size(max = 120) String state,
        @Size(max = 20) String postalCode,
        @Size(max = 120) String country) { }
