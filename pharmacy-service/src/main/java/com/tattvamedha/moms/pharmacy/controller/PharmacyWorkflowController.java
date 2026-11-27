package com.tattvamedha.moms.pharmacy.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.AdjustStockRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispensationDetail;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.DispenseRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ExpiringBatch;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingCancellation;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingPrescription;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.PrescriptionDetail;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReasonRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReceiveStockRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReturnRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockAlert;
import com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyPrescriptionResponse;
import com.tattvamedha.moms.pharmacy.dto.response.StockTransactionResponse;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.RxStatus;
import com.tattvamedha.moms.pharmacy.service.DispensingService;
import com.tattvamedha.moms.pharmacy.service.StockService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/pharmacy")
@Tag(name = "Pharmacy workflow")
@RequiredArgsConstructor
public class PharmacyWorkflowController {

    private static final String READ = "hasAnyAuthority('pharmacy.read', 'internal.service')";

    private final StockService stock;
    private final DispensingService dispensing;

    // ------------------------------------------------------------------ stock

    @PostMapping("/stock/receipts")
    @Operation(summary = "Receive a medicine batch into a store")
    @PreAuthorize("hasAuthority('pharmacy.stock.manage')")
    public ResponseEntity<ApiResponse<MedicineBatchResponse>> receive(@Valid @RequestBody ReceiveStockRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("STOCK_RECEIVED", "Stock received", stock.receive(request)));
    }

    @PostMapping("/batches/{batchId}/adjustments")
    @PreAuthorize("hasAuthority('pharmacy.stock.adjust')")
    public ApiResponse<MedicineBatchResponse> adjust(@PathVariable UUID batchId, @Valid @RequestBody AdjustStockRequest request) {
        return ApiResponse.ok("STOCK_ADJUSTED", "Stock adjusted", stock.adjust(batchId, request));
    }

    @PostMapping("/batches/{batchId}/transfers")
    @io.swagger.v3.oas.annotations.Operation(summary = "Transfer stock of a batch to another store of this hospital")
    @PreAuthorize("hasAuthority('pharmacy.stock.manage')")
    public ApiResponse<com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockTransferResult> transfer(@PathVariable UUID batchId,
            @Valid @RequestBody com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.TransferStockRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return ApiResponse.ok("STOCK_TRANSFERRED", "Stock transferred", stock.transfer(batchId, request, idempotencyKey));
    }

    @PostMapping("/batches/{batchId}/quarantine")
    @PreAuthorize("hasAuthority('pharmacy.stock.adjust')")
    public ApiResponse<MedicineBatchResponse> quarantine(@PathVariable UUID batchId, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("BATCH_QUARANTINED", "Batch quarantined", stock.quarantine(batchId, request.reason()));
    }

    @GetMapping("/batches")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<MedicineBatchResponse>> batches(@RequestParam(required = false) UUID storeId,
                                                                    @RequestParam(required = false) UUID medicineId,
                                                                    @RequestParam(required = false) BatchStatus status,
                                                                    @RequestParam(required = false) String q,
                                                                    @RequestParam(defaultValue = "0") int page,
                                                                    @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(stock.batches(storeId, medicineId, status, q, page, size));
    }

    @GetMapping("/batches/{batchId}/ledger")
    @PreAuthorize(READ)
    public ApiResponse<com.tattvamedha.moms.common.api.PageResponse<StockTransactionResponse>> ledger(@PathVariable UUID batchId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(stock.ledger(batchId, page, size));
    }

    @GetMapping("/alerts/low-stock")
    @PreAuthorize(READ)
    public ApiResponse<com.tattvamedha.moms.common.api.PageResponse<StockAlert>> lowStock(@RequestParam(required = false) UUID storeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(stock.lowStockAlerts(storeId, page, size));
    }

    @GetMapping("/alerts/expiring")
    @PreAuthorize(READ)
    public ApiResponse<com.tattvamedha.moms.common.api.PageResponse<ExpiringBatch>> expiring(@RequestParam(defaultValue = "90") int days,
            @RequestParam(required = false) UUID storeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(stock.expiringWithin(days, storeId, page, size));
    }

    // ------------------------------------------------------------------ prescriptions & dispensing

    @GetMapping("/prescriptions")
    @Operation(summary = "Prescription queue")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<PharmacyPrescriptionResponse>> queue(@RequestParam(required = false) RxStatus status,
                                                                         @RequestParam(required = false) UUID patientId,
                                                                         @RequestParam(required = false) String q,
                                                                         @RequestParam(defaultValue = "0") int page,
                                                                         @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(dispensing.queue(status, patientId, q, page, size));
    }

    @GetMapping("/prescriptions/{id}")
    @PreAuthorize(READ)
    public ApiResponse<PrescriptionDetail> prescription(@PathVariable UUID id) {
        return ApiResponse.ok(dispensing.prescription(id));
    }

    @PostMapping("/prescriptions/{id}/dispense")
    @Operation(summary = "Dispense (FEFO batch allocation, partial dispensing supported)")
    @PreAuthorize("hasAuthority('pharmacy.dispense')")
    public ResponseEntity<ApiResponse<DispensationDetail>> dispense(@PathVariable UUID id, @Valid @RequestBody DispenseRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("MEDICINES_DISPENSED", "Medicines dispensed", dispensing.dispense(id, request)));
    }

    @GetMapping("/dispensations/{id}")
    @PreAuthorize(READ)
    public ApiResponse<DispensationDetail> dispensation(@PathVariable UUID id) {
        return ApiResponse.ok(dispensing.dispensation(id));
    }

    @PostMapping("/dispensations/{id}/returns")
    @PreAuthorize("hasAuthority('pharmacy.return.process')")
    public ApiResponse<DispensationDetail> returns(@PathVariable UUID id, @Valid @RequestBody ReturnRequest request) {
        return ApiResponse.ok("MEDICINES_RETURNED", "Return processed", dispensing.processReturn(id, request));
    }

    // ------------------------------------------------------------------ internal

    @PostMapping("/internal/prescriptions")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> incoming(@Valid @RequestBody IncomingPrescription prescription, @RequestHeader("Idempotency-Key") String key) {
        dispensing.receivePrescription(prescription, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }

    @PostMapping("/internal/prescriptions/cancel")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> cancel(@Valid @RequestBody IncomingCancellation cancellation, @RequestHeader("Idempotency-Key") String key) {
        dispensing.cancelPrescription(cancellation, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }

    @PostMapping("/internal/prescriptions/items/discontinue")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> discontinue(@Valid @RequestBody com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.IncomingItemDiscontinue event,
                                         @RequestHeader("Idempotency-Key") String key) {
        dispensing.discontinueItem(event, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }
}
