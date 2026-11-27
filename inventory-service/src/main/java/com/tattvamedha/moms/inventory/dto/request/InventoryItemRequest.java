package com.tattvamedha.moms.inventory.dto.request;

import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;

/** Create / update payload for Item. Scope (tenant, hospital) is never accepted from the client. */
public record InventoryItemRequest(
        @NotBlank(message = "Code is required") @Size(max = 40, message = "Code must be at most 40 characters") String code,
        @NotBlank(message = "Name is required") @Size(max = 200, message = "Name must be at most 200 characters") String name,
        @NotNull(message = "Category is required") ItemCategory category,
        @NotBlank(message = "Unit of measure is required") @Size(max = 20, message = "Unit of measure must be at most 20 characters") String unitOfMeasure,
        Boolean batchTracked,
        @NotNull(message = "Reorder level is required") @Min(value = 0, message = "Reorder level must be at least 0") Integer reorderLevel,
        @Min(value = 0, message = "Reorder quantity must be at least 0") Integer reorderQuantity,
        @DecimalMin(value = "0", message = "Last purchase price must be at least 0") @Digits(integer = 10, fraction = 2, message = "Last purchase price has too many digits") BigDecimal lastPurchasePrice,
        @NotNull(message = "Gst percent is required") @DecimalMin(value = "0", message = "Gst percent must be at least 0") @DecimalMax(value = "28", message = "Gst percent must be at most 28") @Digits(integer = 3, fraction = 2, message = "Gst percent has too many digits") BigDecimal gstPercent,
        @Size(max = 8, message = "Hsn code must be at most 8 characters") @Pattern(regexp = "^[0-9]{4,8}$", message = "HSN code must be 4-8 digits") String hsnCode) {
}
