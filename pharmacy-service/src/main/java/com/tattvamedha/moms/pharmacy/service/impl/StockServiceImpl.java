package com.tattvamedha.moms.pharmacy.service.impl;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.client.InternalServiceClient;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ResourceUnavailableException;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.AdjustStockRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ExpiringBatch;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.ReceiveStockRequest;
import com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockAlert;
import com.tattvamedha.moms.pharmacy.dto.response.MedicineBatchResponse;
import com.tattvamedha.moms.pharmacy.dto.response.StockTransactionResponse;
import com.tattvamedha.moms.pharmacy.entity.MedicineBatch;
import com.tattvamedha.moms.pharmacy.entity.PharmacyStore;
import com.tattvamedha.moms.pharmacy.entity.StockPolicy;
import com.tattvamedha.moms.pharmacy.entity.StockTransaction;
import com.tattvamedha.moms.pharmacy.entity.enums.BatchStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StockTxnType;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.mapper.MedicineBatchMapper;
import com.tattvamedha.moms.pharmacy.mapper.StockTransactionMapper;
import com.tattvamedha.moms.pharmacy.repository.MedicineBatchRepository;
import com.tattvamedha.moms.pharmacy.repository.PharmacyStoreRepository;
import com.tattvamedha.moms.pharmacy.repository.StockPolicyRepository;
import com.tattvamedha.moms.pharmacy.repository.StockTransactionRepository;
import com.tattvamedha.moms.pharmacy.service.StockService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class StockServiceImpl implements StockService {

    /** One instance at a time for scheduled jobs (absent in plain unit tests). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.common.scheduling.ClusterJobLock jobLock;

    private final MedicineBatchRepository batches;
    private final StockTransactionRepository ledger;
    private final PharmacyStoreRepository stores;
    private final StockPolicyRepository policies;
    private final MedicineBatchMapper batchMapper;
    private final StockTransactionMapper ledgerMapper;
    private final InternalServiceClient client;
    private final ScopeResolver scopes;
    private final AuditPublisher audit;

    @Override
    @Transactional
    public MedicineBatchResponse receive(ReceiveStockRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.sellingPrice().compareTo(r.mrp()) > 0) {
            throw new BusinessRuleException("PRICE_ABOVE_MRP", "Selling price cannot exceed the MRP.");
        }
        PharmacyStore store = activeStore(scope, r.storeId());
        MedicineRef medicine = client.getOptional("medicine-service", "/api/v1/medicines/medicines/" + r.medicineId(),
                        scope.tenantId(), scope.hospitalId(), new ParameterizedTypeReference<ApiResponse<MedicineRef>>() { })
                .map(ApiResponse::data)
                .orElseThrow(() -> new ResourceNotFoundException("MEDICINE_NOT_FOUND", "Medicine was not found in the formulary."));
        MedicineBatch b = batches.findByStore_IdAndMedicineIdAndBatchNumber(store.getId(), r.medicineId(), r.batchNumber().trim())
                .orElse(null);
        if (b == null) {
            b = new MedicineBatch();
            b.setTenantId(scope.tenantId());
            b.setHospitalId(scope.hospitalId());
            b.setStore(store);
            b.setMedicineId(r.medicineId());
            b.setBatchNumber(r.batchNumber().trim());
            b.setQuantityOnHand(0);
        } else {
            b = batches.lockById(b.getId(), scope.tenantId(), scope.hospitalId()).orElseThrow();
            if (!b.getExpiryDate().equals(r.expiryDate())) {
                throw new BusinessRuleException("BATCH_EXPIRY_MISMATCH",
                        "Batch " + b.getBatchNumber() + " already exists with expiry " + b.getExpiryDate() + ".");
            }
        }
        b.setMedicineName(medicine.name());
        b.setExpiryDate(r.expiryDate());
        b.setUnitCost(r.unitCost());
        b.setMrp(r.mrp());
        b.setSellingPrice(r.sellingPrice());
        b.setGstPercent(medicine.gstPercent() == null ? BigDecimal.ZERO : medicine.gstPercent());
        b.setSupplierName(r.supplierName());
        b.setReceivedAt(Instant.now());
        b.setQuantityOnHand(b.getQuantityOnHand() + r.quantity());
        b.setStatus(BatchStatus.ACTIVE);
        batches.save(b);
        record(scope, b, StockTxnType.RECEIPT, r.quantity(), "GOODS_RECEIPT", null, r.referenceDocument());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_STOCK_RECEIVED",
                "MedicineBatch", b.getId(), null, r.quantity() + " units");
        log.info("Stock received batchId={} qty={} store={}", b.getId(), r.quantity(), store.getCode());
        return batchMapper.toResponse(b);
    }

    @Override
    @Transactional
    public MedicineBatchResponse adjust(UUID batchId, AdjustStockRequest r) {
        Scope scope = scopes.hospitalScope();
        if (r.quantityDelta() == 0) {
            throw new BusinessRuleException("ZERO_ADJUSTMENT", "Adjustment quantity cannot be zero.");
        }
        MedicineBatch b = batches.lockById(batchId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Medicine batch"));
        int next = b.getQuantityOnHand() + r.quantityDelta();
        if (next < 0) {
            throw new ResourceUnavailableException("INSUFFICIENT_STOCK", "Adjustment would make the stock negative.");
        }
        b.setQuantityOnHand(next);
        if (next == 0 && b.getStatus() == BatchStatus.ACTIVE) {
            b.setStatus(BatchStatus.EXHAUSTED);
        } else if (next > 0 && b.getStatus() == BatchStatus.EXHAUSTED) {
            b.setStatus(BatchStatus.ACTIVE);
        }
        StockTxnType type = r.quantityDelta() > 0 ? StockTxnType.ADJUSTMENT_IN
                : b.getStatus() == BatchStatus.EXPIRED ? StockTxnType.EXPIRY_WRITE_OFF : StockTxnType.ADJUSTMENT_OUT;
        record(scope, b, type, r.quantityDelta(), "ADJUSTMENT", null, r.reason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_STOCK_ADJUSTED",
                "MedicineBatch", b.getId(), null, r.quantityDelta() + ": " + r.reason());
        log.info("Stock adjusted batchId={} delta={}", b.getId(), r.quantityDelta());
        return batchMapper.toResponse(b);
    }

    @Override
    @Transactional
    public com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockTransferResult transfer(UUID batchId,
            com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.TransferStockRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        UUID transferId = idempotencyKey == null || idempotencyKey.isBlank() ? UUID.randomUUID()
                : UUID.nameUUIDFromBytes(("pharmacy-transfer:" + scope.tenantId() + ":" + scope.hospitalId() + ":"
                        + idempotencyKey.trim()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        List<StockTransaction> earlier = ledger.findByTenantIdAndHospitalIdAndReferenceTypeAndReferenceId(
                scope.tenantId(), scope.hospitalId(), "TRANSFER", transferId);
        if (!earlier.isEmpty()) {
            MedicineBatch out = null;
            MedicineBatch in = null;
            for (StockTransaction t : earlier) {
                if (t.getTransactionType() == StockTxnType.TRANSFER_OUT) {
                    out = t.getBatch();
                } else if (t.getTransactionType() == StockTxnType.TRANSFER_IN) {
                    in = t.getBatch();
                }
            }
            if (out == null || in == null || !out.getId().equals(batchId)) {
                throw new com.tattvamedha.moms.common.exception.BusinessRuleException("IDEMPOTENCY_KEY_REUSED",
                        "This request key was already used for a different stock transfer.");
            }
            return new com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockTransferResult(transferId,
                    batchMapper.toResponse(out), batchMapper.toResponse(in));
        }
        MedicineBatch source = batches.lockById(batchId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Medicine batch"));
        if (source.getStatus() != BatchStatus.ACTIVE) {
            throw new BusinessRuleException("BATCH_NOT_TRANSFERABLE",
                    "Only stock of an active batch can be transferred. This batch is " + source.getStatus().name().toLowerCase() + ".");
        }
        if (source.getExpiryDate() != null && source.getExpiryDate().isBefore(LocalDate.now())) {
            throw new BusinessRuleException("BATCH_EXPIRED", "Expired stock cannot be transferred.");
        }
        PharmacyStore target = activeStore(scope, r.targetStoreId());
        if (target.getId().equals(source.getStore().getId())) {
            throw new BusinessRuleException("SAME_STORE_TRANSFER", "Choose a different store to transfer the stock to.");
        }
        if (r.quantity() > source.getQuantityOnHand()) {
            throw new ResourceUnavailableException("INSUFFICIENT_STOCK",
                    "Only " + source.getQuantityOnHand() + " units of this batch are in stock.");
        }
        MedicineBatch dest = batches.findByStore_IdAndMedicineIdAndBatchNumber(target.getId(), source.getMedicineId(),
                source.getBatchNumber()).orElse(null);
        if (dest == null) {
            dest = new MedicineBatch();
            dest.setTenantId(scope.tenantId());
            dest.setHospitalId(scope.hospitalId());
            dest.setStore(target);
            dest.setMedicineId(source.getMedicineId());
            dest.setMedicineName(source.getMedicineName());
            dest.setBatchNumber(source.getBatchNumber());
            dest.setExpiryDate(source.getExpiryDate());
            dest.setUnitCost(source.getUnitCost());
            dest.setMrp(source.getMrp());
            dest.setSellingPrice(source.getSellingPrice());
            dest.setGstPercent(source.getGstPercent());
            dest.setSupplierName(source.getSupplierName());
            dest.setReceivedAt(Instant.now());
            dest.setQuantityOnHand(0);
            dest.setStatus(BatchStatus.ACTIVE);
        } else {
            dest = batches.lockById(dest.getId(), scope.tenantId(), scope.hospitalId()).orElseThrow();
            if (!dest.getExpiryDate().equals(source.getExpiryDate())) {
                throw new BusinessRuleException("BATCH_EXPIRY_MISMATCH",
                        "Batch " + dest.getBatchNumber() + " already exists in " + target.getName() + " with a different expiry date.");
            }
            if (dest.getStatus() == BatchStatus.QUARANTINED || dest.getStatus() == BatchStatus.EXPIRED) {
                throw new BusinessRuleException("BATCH_NOT_TRANSFERABLE",
                        "Batch " + dest.getBatchNumber() + " is " + dest.getStatus().name().toLowerCase() + " in " + target.getName() + ".");
            }
        }
        source.setQuantityOnHand(source.getQuantityOnHand() - r.quantity());
        if (source.getQuantityOnHand() == 0) {
            source.setStatus(BatchStatus.EXHAUSTED);
        }
        dest.setQuantityOnHand(dest.getQuantityOnHand() + r.quantity());
        dest.setStatus(BatchStatus.ACTIVE);
        batches.save(source);
        batches.save(dest);
        record(scope, source, StockTxnType.TRANSFER_OUT, -r.quantity(), "TRANSFER", transferId, r.reason());
        record(scope, dest, StockTxnType.TRANSFER_IN, r.quantity(), "TRANSFER", transferId, r.reason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_STOCK_TRANSFERRED",
                "MedicineBatch", source.getId(), null, r.quantity() + " units to store " + target.getCode());
        log.info("Stock transferred transferId={} sourceBatch={} destBatch={} qty={}", transferId, source.getId(), dest.getId(), r.quantity());
        if (transferAlerts != null) {
            transferAlerts.evaluate(scope.tenantId(), scope.hospitalId());
        }
        return new com.tattvamedha.moms.pharmacy.dto.PharmacyDtos.StockTransferResult(transferId,
                batchMapper.toResponse(source), batchMapper.toResponse(dest));
    }

    /** Low-stock alerts after a transfer empties a store (optional so unit tests can construct this class without it). */
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.tattvamedha.moms.pharmacy.service.PharmacyAlertService transferAlerts;

    @Override
    @Transactional
    public MedicineBatchResponse quarantine(UUID batchId, String reason) {
        Scope scope = scopes.hospitalScope();
        MedicineBatch b = batches.lockById(batchId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Medicine batch"));
        if (b.getStatus() != BatchStatus.ACTIVE) {
            throw new InvalidStateTransitionException("Only an active batch can be quarantined.");
        }
        b.setStatus(BatchStatus.QUARANTINED);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "PHARMACY_BATCH_QUARANTINED",
                "MedicineBatch", b.getId(), null, reason);
        return batchMapper.toResponse(b);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MedicineBatchResponse> batches(UUID storeId, UUID medicineId, BatchStatus status, String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<MedicineBatch>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("store.id", storeId),
                Specs.eq("medicineId", medicineId), Specs.eq("status", status), Specs.search(q, "medicineName", "batchNumber"));
        return PageResponse.of(batches.findAll(spec, PageRequests.of(page, size, "expiryDate,asc",
                Set.of("expiryDate", "medicineName", "quantityOnHand"), "expiryDate,asc")), batchMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<StockTransactionResponse> ledger(UUID batchId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        batches.findByIdAndTenantIdAndHospitalId(batchId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Medicine batch"));
        return com.tattvamedha.moms.common.api.PageResponse.of(ledger.findByBatch_Id(batchId, com.tattvamedha.moms.common.api.PageRequests.newestFirst(page, size)), ledgerMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<StockAlert> lowStockAlerts(UUID storeId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var rows = batches.lowStock(scope.tenantId(), scope.hospitalId(), storeId, LocalDate.now(),
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), com.tattvamedha.moms.common.api.PageRequests.MAX_LIST_PAGE_SIZE)));
        return com.tattvamedha.moms.common.api.PageResponse.of(rows, r -> new StockAlert(r.getStoreId(), r.getStoreName(), r.getMedicineId(), r.getMedicineName(),
                r.getUsableQuantity().longValue(), r.getReorderLevel().intValue(),
                r.getUsableQuantity().longValue() == 0 ? "OUT_OF_STOCK" : "BELOW_REORDER_LEVEL"));
    }

    @Override
    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<ExpiringBatch> expiringWithin(int days, UUID storeId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        LocalDate until = LocalDate.now().plusDays(Math.min(Math.max(1, days), 3650));
        var order = org.springframework.data.domain.Sort.by("expiryDate").ascending();
        return com.tattvamedha.moms.common.api.PageResponse.of(batches.expiring(scope.tenantId(), scope.hospitalId(), storeId, until, com.tattvamedha.moms.common.api.PageRequests.bounded(page, size, order)),
                b -> new ExpiringBatch(b.getId(), b.getStore().getId(), b.getMedicineId(), b.getMedicineName(),
                        b.getBatchNumber(), b.getExpiryDate(), b.getQuantityOnHand()));
    }

    /** Daily: batches past expiry become unavailable for dispensing (stock retained for physical disposal). */

    /** Scheduled entry point: runs on one instance at a time when the service is scaled out (scale update, 6 Dec 2026). */
    @Scheduled(cron = "${moms.pharmacy.expiry-cron:0 5 0 * * *}", zone = "Asia/Kolkata")
    public void markExpiredBatchesOnSchedule() {
        if (jobLock == null) {
            markExpiredBatches();
            return;
        }
        jobLock.runExclusiveInTransaction("pharmacy.batch-expiry", java.time.Duration.ofMinutes(30), java.time.Duration.ofMinutes(5), () -> markExpiredBatches());
    }

    @Override
    @Transactional
    public int markExpiredBatches() {
        int n = batches.markExpired(LocalDate.now());
        if (n > 0) {
            log.warn("Marked {} medicine batch(es) as expired", n);
        }
        return n;
    }

    void record(Scope scope, MedicineBatch b, StockTxnType type, int qty, String refType, UUID refId, String reason) {
        StockTransaction t = new StockTransaction();
        t.setTenantId(scope.tenantId());
        t.setHospitalId(scope.hospitalId());
        t.setBatch(b);
        t.setTransactionType(type);
        t.setQuantity(qty);
        t.setBalanceAfter(b.getQuantityOnHand());
        t.setReferenceType(refType);
        t.setReferenceId(refId);
        t.setReason(reason);
        t.setPerformedBy(scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId());
        ledger.save(t);
    }

    private PharmacyStore activeStore(Scope scope, UUID storeId) {
        PharmacyStore s = stores.findByIdAndTenantIdAndHospitalId(storeId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Pharmacy store"));
        if (s.getStatus() != StoreStatus.ACTIVE) {
            throw new BusinessRuleException("STORE_INACTIVE", "The pharmacy store '" + s.getName() + "' is inactive.");
        }
        return s;
    }

    public record MedicineRef(UUID id, String name, String genericName, String status, BigDecimal gstPercent) {
    }
}
