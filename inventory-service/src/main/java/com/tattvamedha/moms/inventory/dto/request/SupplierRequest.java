package com.tattvamedha.moms.inventory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Supplier. Scope (tenant, hospital) is never accepted from the client. */
public record SupplierRequest(
        @NotBlank(message = "Code is required") @Size(max = 30, message = "Code must be at most 30 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @Size(max = 15, message = "Gstin must be at most 15 characters") @Pattern(regexp = "^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$", message = "Enter a valid 15-character GSTIN") String gstin,
        @Size(max = 60, message = "Drug license number must be at most 60 characters") String drugLicenseNumber,
        @Size(max = 150, message = "Contact person must be at most 150 characters") String contactPerson,
        @Size(max = 10, message = "Mobile must be at most 10 characters") @Pattern(regexp = "^[6-9][0-9]{9}$", message = "Enter a valid 10-digit mobile number") String mobile,
        @Size(max = 200, message = "Email must be at most 200 characters") @Email(message = "Enter a valid email address") String email,
        @Size(max = 500, message = "Address must be at most 500 characters") String address,
        @Min(value = 0, message = "Payment terms days must be at least 0") @Max(value = 365, message = "Payment terms days must be at most 365") Integer paymentTermsDays) {
}
