package com.tattvamedha.moms.pharmacy.dto;

import com.tattvamedha.moms.pharmacy.dto.response.DispensationLineResponse;
import com.tattvamedha.moms.pharmacy.dto.response.DispensationResponse;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionItemResponse;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public final class PharmacyDtos {

    private PharmacyDtos() {
    }

    public record ReceiveStockRequest(
            @NotNull(message = "Store is required") UUID storeId,
            @NotNull(message = "Medicine is required") UUID medicineId,
            @NotBlank(message = "Batch number is required") @Size(max = 60) String batchNumber,
            @NotNull(message = "Expiry date is required") @Future(message = "Expired stock cannot be received") LocalDate expiryDate,
            @NotNull @Min(value = 1, message = "Quantity must be at least 1") @Max(1_000_000) Integer quantity,
            @NotNull @DecimalMin(value = "0", message = "Cost cannot be negative") BigDecimal unitCost,
            @NotNull @DecimalMin("0") BigDecimal mrp,
            @NotNull @DecimalMin("0") BigDecimal sellingPrice,
            @Size(max = 200) String supplierName,
            @Size(max = 60) String referenceDocument) {
    }

    public record AdjustStockRequest(
            @NotNull(message = "Quantity change is required") Integer quantityDelta,
            @NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record TransferStockRequest(
            @NotNull(message = "Destination store is required") UUID targetStoreId,
            @NotNull @Min(value = 1, message = "Quantity must be at least 1") @Max(1_000_000) Integer quantity,
            @NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    /** The result of a transfer: the transfer id (shared by both ledger rows) and both batches after the move. */
    public record StockTransferResult(UUID transferId,
                                      com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse source,
                                      com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse destination) {
    }

    public record ReasonRequest(@NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    public record DispenseLineRequest(
            @NotNull(message = "Prescription item is required") UUID prescriptionItemId,
            @NotNull @Min(value = 1, message = "Quantity must be at least 1") Integer quantity,
            UUID batchId) {
    }

    public record DispenseRequest(
            @NotNull(message = "Store is required") UUID storeId,
            @NotEmpty(message = "Select at least one item to dispense") List<@Valid DispenseLineRequest> lines,
            @Size(max = 1000) String counsellingNotes) {
    }

    public record ReturnLineRequest(@NotNull UUID dispensationLineId, @NotNull @Min(1) Integer quantity) {
    }

    public record ReturnRequest(
            @NotEmpty List<@Valid ReturnLineRequest> lines,
            @NotBlank(message = "Return reason is required") @Size(max = 500) String reason) {
    }

    /** Delivered by treatment-service. */
    public record IncomingPrescription(
            @NotNull UUID prescriptionId, @NotBlank String prescriptionNumber, @NotNull UUID encounterId, UUID admissionId,
            @NotNull UUID patientId, @NotBlank String patientName, String patientUhid, @NotNull UUID prescriberId,
            @NotBlank String prescriberName, @NotNull Instant issuedAt, @NotEmpty List<@Valid IncomingItem> items) {
    }

    public record IncomingItem(@NotNull UUID prescriptionItemId, @NotNull UUID medicineId, @NotBlank String medicineName,
                               String dose, String route, String frequency, Integer durationDays, @NotNull @Min(1) Integer quantity,
                               String instructions) {
    }

    public record IncomingCancellation(@NotNull UUID prescriptionId, String reason) {
    }

    /** From treatment-service: the doctor stopped one medicine (prescriptionItemId is the treatment item id). */
    public record IncomingItemDiscontinue(@NotNull UUID prescriptionId, @NotNull UUID prescriptionItemId, String reason) {
    }

    public record PrescriptionDetail(PharmacyPrescriptionResponse prescription, List<PharmacyPrescriptionItemResponse> items,
                                     List<DispensationResponse> dispensations) {
    }

    public record DispensationDetail(DispensationResponse dispensation, List<DispensationLineResponse> lines) {
    }

    public record StockAlert(UUID storeId, String storeName, UUID medicineId, String medicineName, long usableQuantity,
                             int reorderLevel, String alertType) {
    }

    public record ExpiringBatch(UUID batchId, UUID storeId, UUID medicineId, String medicineName, String batchNumber,
                                LocalDate expiryDate, int quantityOnHand) {
    }
}
