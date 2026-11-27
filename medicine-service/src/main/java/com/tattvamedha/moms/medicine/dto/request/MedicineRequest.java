package com.tattvamedha.moms.medicine.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;

/** Create / update payload for Medicine. Scope (tenant, hospital) is never accepted from the client. */
public record MedicineRequest(
        @NotBlank(message = "Medicine code is required") @Size(max = 40, message = "Medicine code must be at most 40 characters") String medicineCode,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @NotBlank(message = "Generic name is required") @Size(max = 200, message = "Generic name must be at most 200 characters") String genericName,
        @Size(max = 200, message = "Brand name must be at most 200 characters") String brandName,
        @Size(max = 200, message = "Manufacturer must be at most 200 characters") String manufacturer,
        @NotBlank(message = "Strength is required") @Size(max = 60, message = "Strength must be at most 60 characters") String strength,
        @NotNull(message = "Dosage form is required") DosageForm dosageForm,
        @NotBlank(message = "Unit of issue is required") @Size(max = 30, message = "Unit of issue must be at most 30 characters") String unitOfIssue,
        @NotNull(message = "Schedule category is required") ScheduleCategory scheduleCategory,
        Boolean controlledSubstance,
        Boolean highAlert,
        Boolean requiresColdChain,
        @Size(max = 8, message = "Hsn code must be at most 8 characters") @Pattern(regexp = "^[0-9]{4,8}$", message = "HSN code must be 4-8 digits") String hsnCode,
        @NotNull(message = "Gst percent is required") @DecimalMin(value = "0", message = "Gst percent must be at least 0") @DecimalMax(value = "28", message = "Gst percent must be at most 28") @Digits(integer = 3, fraction = 2, message = "Gst percent has too many digits") BigDecimal gstPercent,
        @DecimalMin(value = "0", message = "Mrp must be at least 0") @Digits(integer = 10, fraction = 2, message = "Mrp has too many digits") BigDecimal mrp,
        UUID billingServiceId,
        @Size(max = 2000, message = "Warnings must be at most 2000 characters") String warnings) {
}
