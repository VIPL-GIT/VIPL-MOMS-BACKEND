package com.tattvamedha.moms.integration.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.integration.entity.enums.SystemType;

/** Create / update payload for External system. Scope (tenant, hospital) is never accepted from the client. */
public record ExternalSystemRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 150, message = "Name must be at most 150 characters") String name,
        @NotNull(message = "System type is required") SystemType systemType,
        @NotBlank(message = "Base url is required") @Size(max = 500, message = "Base url must be at most 500 characters") @Pattern(regexp = "^https://.+", message = "Only HTTPS endpoints are allowed") String baseUrl,
        @Size(max = 150, message = "Credential secret name must be at most 150 characters") String credentialSecretName,
        @Size(max = 1000, message = "Notes must be at most 1000 characters") String notes) {
}
