package com.tattvamedha.moms.servicecatalog.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Service category. Scope (tenant, hospital) is never accepted from the client. */
public record ServiceCategoryRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 150, message = "Name must be at most 150 characters") String name,
        @Size(max = 500, message = "Description must be at most 500 characters") String description) {
}
