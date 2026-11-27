package com.tattvamedha.moms.inventory.dto.request;

import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Store with a mandatory reason trail. */
public record InventoryStoreStatusRequest(
        @NotNull(message = "Status is required") MasterStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
