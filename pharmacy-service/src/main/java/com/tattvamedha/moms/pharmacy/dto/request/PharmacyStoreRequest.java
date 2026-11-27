package com.tattvamedha.moms.pharmacy.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreType;

/** Create / update payload for Pharmacy store. Scope (tenant, hospital) is never accepted from the client. */
public record PharmacyStoreRequest(
        @NotBlank(message = "Code is required") @Size(max = 30, message = "Code must be at most 30 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 150, message = "Name must be at most 150 characters") String name,
        @NotNull(message = "Store type is required") StoreType storeType,
        @Size(max = 200, message = "Location must be at most 200 characters") String location,
        @Size(max = 60, message = "Drug license number must be at most 60 characters") String drugLicenseNumber) {
}
