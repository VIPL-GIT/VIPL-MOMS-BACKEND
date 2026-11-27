package com.tattvamedha.moms.inventory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;


/** Create / update payload for Store. Scope (tenant, hospital) is never accepted from the client. */
public record InventoryStoreRequest(
        @NotBlank(message = "Code is required") @Size(max = 30, message = "Code must be at most 30 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 150, message = "Name must be at most 150 characters") String name,
        UUID departmentId,
        Boolean centralStore) {
}
