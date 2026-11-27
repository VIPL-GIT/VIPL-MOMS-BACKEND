package com.tattvamedha.moms.pharmacy.dto.request;

import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Pharmacy store with a mandatory reason trail. */
public record PharmacyStoreStatusRequest(
        @NotNull(message = "Status is required") StoreStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
