package com.tattvamedha.moms.medicine.dto.request;

import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Status change for Medicine with a mandatory reason trail. */
public record MedicineStatusRequest(
        @NotNull(message = "Status is required") MedicineStatus status,
        @Size(max = 500, message = "Reason must be at most 500 characters") String reason) {
}
