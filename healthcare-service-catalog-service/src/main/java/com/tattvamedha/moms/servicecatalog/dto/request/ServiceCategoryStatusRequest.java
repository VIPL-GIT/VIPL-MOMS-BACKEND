package com.tattvamedha.moms.servicecatalog.dto.request;

import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Service category with a mandatory reason trail. */
public record ServiceCategoryStatusRequest(
        @NotNull(message = "Status is required") CatalogStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
