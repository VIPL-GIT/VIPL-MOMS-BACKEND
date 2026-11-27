package com.tattvamedha.moms.inventory.dto.request;

import com.tattvamedha.moms.inventory.entity.enums.AssetStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Asset with a mandatory reason trail. */
public record AssetStatusRequest(
        @NotNull(message = "Status is required") AssetStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
