package com.tattvamedha.moms.pharmacy.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.AdjustStockRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ExpiringBatch;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReceiveStockRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockAlert;
import com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse;
import com.tattvamedha.moms.pharmacy.dto.response.StockTransactionResponse;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;
import java.util.List;
import java.util.UUID;

/** Batch-level pharmacy stock with an append-only ledger. */
public interface StockService {

    MedicineBatchResponse receive(ReceiveStockRequest request);

    MedicineBatchResponse adjust(UUID batchId, AdjustStockRequest request);

    /**
     * Moves stock of one batch to another active store of the same hospital (same medicine, batch number, expiry
     * and prices). {@code idempotencyKey} (optional) makes a retried request return the first result.
     */
    com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockTransferResult transfer(UUID batchId,
            com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.TransferStockRequest request, String idempotencyKey);

    MedicineBatchResponse quarantine(UUID batchId, String reason);

    PageResponse<MedicineBatchResponse> batches(UUID storeId, UUID medicineId, BatchStatus status, String q, int page, int size);

    com.tattvamedha.moms.common.api.PageResponse<StockTransactionResponse> ledger(UUID batchId, int page, int size);

    com.tattvamedha.moms.common.api.PageResponse<StockAlert> lowStockAlerts(UUID storeId, int page, int size);

    com.tattvamedha.moms.common.api.PageResponse<ExpiringBatch> expiringWithin(int days, UUID storeId, int page, int size);

    int markExpiredBatches();
}
