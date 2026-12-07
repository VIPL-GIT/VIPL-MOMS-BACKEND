package com.tattvamedha.moms.inventory.service;

import com.tattvamedha.moms.common.api.PageRequests;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.common.audit.AuditPublisher;
import com.tattvamedha.moms.inventory.approval.ProcurementApprovalChecks;
import com.tattvamedha.moms.common.audit.AuditPublisher.AuditCategory;
import com.tattvamedha.moms.common.exception.BusinessRuleException;
import com.tattvamedha.moms.common.exception.InvalidStateTransitionException;
import com.tattvamedha.moms.common.exception.ResourceNotFoundException;
import com.tattvamedha.moms.common.exception.ResourceUnavailableException;
import com.tattvamedha.moms.common.exception.ScopeViolationException;
import com.tattvamedha.moms.common.numbering.DocumentNumberService;
import com.tattvamedha.moms.common.persistence.Specs;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import com.tattvamedha.moms.inventory.dto.response.GoodsReceiptResponse;
import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderLineResponse;
import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderResponse;
import com.tattvamedha.moms.inventory.dto.response.PurchaseRequisitionResponse;
import com.tattvamedha.moms.inventory.dto.response.StockBalanceResponse;
import com.tattvamedha.moms.inventory.entity.GoodsReceipt;
import com.tattvamedha.moms.inventory.entity.InventoryItem;
import com.tattvamedha.moms.inventory.entity.InventoryStore;
import com.tattvamedha.moms.inventory.entity.PurchaseOrder;
import com.tattvamedha.moms.inventory.entity.PurchaseOrderLine;
import com.tattvamedha.moms.inventory.entity.PurchaseRequisition;
import com.tattvamedha.moms.inventory.entity.PurchaseRequisitionLine;
import com.tattvamedha.moms.inventory.entity.StockBalance;
import com.tattvamedha.moms.inventory.entity.StockMovement;
import com.tattvamedha.moms.inventory.entity.Supplier;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.entity.enums.MovementType;
import com.tattvamedha.moms.inventory.entity.enums.PurchaseOrderStatus;
import com.tattvamedha.moms.inventory.entity.enums.RequisitionStatus;
import com.tattvamedha.moms.inventory.mapper.GoodsReceiptMapper;
import com.tattvamedha.moms.inventory.mapper.PurchaseOrderLineMapper;
import com.tattvamedha.moms.inventory.mapper.PurchaseOrderMapper;
import com.tattvamedha.moms.inventory.mapper.PurchaseRequisitionMapper;
import com.tattvamedha.moms.inventory.mapper.StockBalanceMapper;
import com.tattvamedha.moms.inventory.repository.GoodsReceiptRepository;
import com.tattvamedha.moms.inventory.repository.InventoryItemRepository;
import com.tattvamedha.moms.inventory.repository.InventoryStoreRepository;
import com.tattvamedha.moms.inventory.repository.PurchaseOrderLineRepository;
import com.tattvamedha.moms.inventory.repository.PurchaseOrderRepository;
import com.tattvamedha.moms.inventory.repository.PurchaseRequisitionLineRepository;
import com.tattvamedha.moms.inventory.repository.PurchaseRequisitionRepository;
import com.tattvamedha.moms.inventory.repository.StockBalanceRepository;
import com.tattvamedha.moms.inventory.repository.StockMovementRepository;
import com.tattvamedha.moms.inventory.repository.SupplierRepository;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Procure-to-stock (Flow J): requisition -> purchase order -> goods receipt -> stock -> department issue. */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProcurementService {

    private final PurchaseRequisitionRepository requisitions;
    private final PurchaseRequisitionLineRepository requisitionLines;
    private final PurchaseOrderRepository orders;
    private final PurchaseOrderLineRepository orderLines;
    private final GoodsReceiptRepository receipts;
    private final StockBalanceRepository balances;
    private final StockMovementRepository movements;
    private final SupplierRepository suppliers;
    private final InventoryStoreRepository stores;
    private final InventoryItemRepository items;
    private final PurchaseRequisitionMapper requisitionMapper;
    private final PurchaseOrderMapper orderMapper;
    private final PurchaseOrderLineMapper orderLineMapper;
    private final GoodsReceiptMapper receiptMapper;
    private final StockBalanceMapper balanceMapper;
    private final ScopeResolver scopes;
    private final DocumentNumberService numbers;
    private final AuditPublisher audit;
    private final com.tattvamedha.moms.common.client.ReferenceDataClient departmentRefs;
    private final ProcurementApprovalChecks approvalChecks;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private InventoryAlertService alerts;

    public record LineRequest(@NotNull UUID itemId, @NotNull @Min(1) Integer quantity) {
    }

    public record RequisitionRequest(@NotNull UUID storeId, @NotBlank @Size(max = 1000) String justification,
                                     @NotEmpty List<@Valid LineRequest> lines) {
    }

    public record DecisionRequest(@NotNull Boolean approve, @Size(max = 500) String remarks) {
    }

    public record PoLineRequest(@NotNull UUID itemId, @NotNull @Min(1) Integer quantity, @NotNull @DecimalMin("0") BigDecimal unitPrice) {
    }

    public record PurchaseOrderRequest(@NotNull UUID supplierId, @NotNull UUID storeId, UUID requisitionId, LocalDate expectedDeliveryDate,
                                       @NotEmpty List<@Valid PoLineRequest> lines) {
    }

    public record GrnLineRequest(@NotNull UUID purchaseOrderLineId, @NotNull @Min(1) Integer quantity,
                                 @Size(max = 60) String batchNumber, LocalDate expiryDate) {
    }

    public record GoodsReceiptRequest(@NotBlank @Size(max = 60) String supplierInvoiceNumber,
                                      @NotNull @PastOrPresent LocalDate supplierInvoiceDate, @Size(max = 500) String remarks,
                                      @NotEmpty List<@Valid GrnLineRequest> lines) {
    }

    public record IssueRequest(@NotNull UUID storeId, @NotNull UUID itemId, @NotNull @Min(1) Integer quantity,
                               @NotNull UUID departmentId, @NotBlank @Size(max = 500) String purpose) {
    }

    public record TransferRequest(@NotNull(message = "Source store is required") UUID sourceStoreId,
                                  @NotNull(message = "Destination store is required") UUID targetStoreId,
                                  @NotNull(message = "Item is required") UUID itemId,
                                  @NotNull @Min(value = 1, message = "Quantity must be at least 1") Integer quantity,
                                  @NotBlank(message = "Reason is required") @Size(max = 500) String reason) {
    }

    /** The transfer id (shared by every movement of the transfer) and the destination balances after the move. */
    public record TransferResult(UUID transferId, List<StockBalanceResponse> destination) {
    }

    public record AdjustRequest(@NotNull Integer quantityDelta, @NotBlank @Size(max = 500) String reason) {
    }

    public record PurchaseOrderDetail(PurchaseOrderResponse order, List<PurchaseOrderLineResponse> lines, List<GoodsReceiptResponse> receipts) {
    }

    public record ReorderAlert(UUID storeId, String storeName, UUID itemId, String itemCode, String itemName, long onHand,
                               int reorderLevel, Integer reorderQuantity) {
    }

    // ------------------------------------------------------------------ requisitions

    @Transactional
    public PurchaseRequisitionResponse requisition(RequisitionRequest r) {
        Scope scope = scopes.hospitalScope();
        InventoryStore store = store(scope, r.storeId());
        uniqueItems(r.lines().stream().map(LineRequest::itemId).toList());
        PurchaseRequisition pr = new PurchaseRequisition();
        pr.setTenantId(scope.tenantId());
        pr.setHospitalId(scope.hospitalId());
        pr.setRequisitionNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "PR"));
        pr.setStore(store);
        pr.setRequestedBy(actor(scope));
        pr.setJustification(r.justification());
        pr.setStatus(RequisitionStatus.SUBMITTED);
        requisitions.save(pr);
        for (LineRequest l : r.lines()) {
            PurchaseRequisitionLine line = new PurchaseRequisitionLine();
            line.setTenantId(scope.tenantId());
            line.setHospitalId(scope.hospitalId());
            line.setRequisition(pr);
            line.setItem(item(scope, l.itemId()));
            line.setQuantity(l.quantity());
            requisitionLines.save(line);
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "REQUISITION_SUBMITTED", "PurchaseRequisition",
                pr.getId(), null, r.lines().size() + " line(s)");
        return requisitionMapper.toResponse(pr);
    }

    @Transactional
    public PurchaseRequisitionResponse decide(UUID id, DecisionRequest r) {
        Scope scope = scopes.hospitalScope();
        PurchaseRequisition pr = requisitions.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Purchase requisition"));
        if (pr.getStatus() != RequisitionStatus.SUBMITTED) {
            throw new InvalidStateTransitionException("Only a submitted requisition can be approved or rejected.");
        }
        boolean samePerson = Objects.equals(pr.getRequestedBy(), actor(scope));
        if (samePerson && approvalChecks.secondPersonRequired(ProcurementApprovalChecks.REQUISITION, scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_APPROVAL_NOT_ALLOWED", "Requisitions must be approved by someone other than the requester.");
        }
        pr.setStatus(r.approve() ? RequisitionStatus.APPROVED : RequisitionStatus.REJECTED);
        pr.setApprovedBy(actor(scope));
        pr.setDecidedAt(Instant.now());
        pr.setDecisionRemarks(r.remarks());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "REQUISITION_" + pr.getStatus(), "PurchaseRequisition",
                pr.getId(), null, samePerson ? joinNote(r.remarks(), "Raised and decided by the same person (hospital allows one-person approval).") : r.remarks());
        return requisitionMapper.toResponse(pr);
    }

    // ------------------------------------------------------------------ purchase orders

    @Transactional
    public PurchaseOrderDetail createOrder(PurchaseOrderRequest r) {
        Scope scope = scopes.hospitalScope();
        Supplier supplier = suppliers.findByIdAndTenantIdAndHospitalId(r.supplierId(), scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Supplier"));
        if (supplier.getStatus() != MasterStatus.ACTIVE) {
            throw new BusinessRuleException("SUPPLIER_NOT_ACTIVE", "Supplier " + supplier.getName() + " is " + supplier.getStatus().name().toLowerCase() + ".");
        }
        uniqueItems(r.lines().stream().map(PoLineRequest::itemId).toList());
        PurchaseRequisition pr = null;
        if (r.requisitionId() != null) {
            pr = requisitions.findByIdAndTenantIdAndHospitalId(r.requisitionId(), scope.tenantId(), scope.hospitalId())
                    .orElseThrow(() -> new ResourceNotFoundException("Purchase requisition"));
            if (pr.getStatus() != RequisitionStatus.APPROVED) {
                throw new InvalidStateTransitionException("Purchase orders can only be raised against an approved requisition.");
            }
            pr.setStatus(RequisitionStatus.ORDERED);
        }
        PurchaseOrder po = new PurchaseOrder();
        po.setTenantId(scope.tenantId());
        po.setHospitalId(scope.hospitalId());
        po.setPoNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "PO"));
        po.setSupplier(supplier);
        po.setStore(store(scope, r.storeId()));
        po.setRequisition(pr);
        po.setExpectedDeliveryDate(r.expectedDeliveryDate());
        po.setStatus(PurchaseOrderStatus.DRAFT);
        po.setCreatedByStaff(actor(scope));
        po.setSubtotal(BigDecimal.ZERO);
        po.setTaxAmount(BigDecimal.ZERO);
        po.setTotalAmount(BigDecimal.ZERO);
        orders.save(po);
        BigDecimal subtotal = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (PoLineRequest l : r.lines()) {
            InventoryItem item = item(scope, l.itemId());
            BigDecimal base = l.unitPrice().multiply(BigDecimal.valueOf(l.quantity())).setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTax = base.multiply(item.getGstPercent()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            PurchaseOrderLine line = new PurchaseOrderLine();
            line.setTenantId(scope.tenantId());
            line.setHospitalId(scope.hospitalId());
            line.setPurchaseOrder(po);
            line.setItem(item);
            line.setQuantityOrdered(l.quantity());
            line.setQuantityReceived(0);
            line.setUnitPrice(l.unitPrice());
            line.setGstPercent(item.getGstPercent());
            line.setLineTotal(base.add(lineTax));
            orderLines.save(line);
            subtotal = subtotal.add(base);
            tax = tax.add(lineTax);
        }
        po.setSubtotal(subtotal);
        po.setTaxAmount(tax);
        po.setTotalAmount(subtotal.add(tax));
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PURCHASE_ORDER_CREATED", "PurchaseOrder",
                po.getId(), null, po.getTotalAmount().toPlainString());
        return detail(po);
    }

    @Transactional
    public PurchaseOrderDetail approveOrder(UUID id) {
        Scope scope = scopes.hospitalScope();
        PurchaseOrder po = lockOrder(scope, id);
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new InvalidStateTransitionException("Only a draft purchase order can be approved.");
        }
        boolean samePerson = Objects.equals(po.getCreatedByStaff(), actor(scope));
        if (samePerson && approvalChecks.secondPersonRequired(ProcurementApprovalChecks.PURCHASE_ORDER, scope.tenantId(), scope.hospitalId())) {
            throw new ScopeViolationException("SELF_APPROVAL_NOT_ALLOWED", "Purchase orders must be approved by someone other than the creator.");
        }
        po.setStatus(PurchaseOrderStatus.APPROVED);
        po.setApprovedBy(actor(scope));
        po.setApprovedAt(Instant.now());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PURCHASE_ORDER_APPROVED", "PurchaseOrder", po.getId(), null,
                samePerson ? "Created and approved by the same person (hospital allows one-person approval)." : null);
        return detail(po);
    }

    @Transactional
    public PurchaseOrderDetail sendOrder(UUID id) {
        Scope scope = scopes.hospitalScope();
        PurchaseOrder po = lockOrder(scope, id);
        if (po.getStatus() != PurchaseOrderStatus.APPROVED) {
            throw new InvalidStateTransitionException("Approve the purchase order before sending it to the supplier.");
        }
        po.setStatus(PurchaseOrderStatus.SENT);
        po.setSentAt(Instant.now());
        return detail(po);
    }

    @Transactional
    public PurchaseOrderDetail cancelOrder(UUID id, String reason) {
        Scope scope = scopes.hospitalScope();
        PurchaseOrder po = lockOrder(scope, id);
        if (po.getStatus() == PurchaseOrderStatus.PARTIALLY_RECEIVED || po.getStatus() == PurchaseOrderStatus.RECEIVED
                || po.getStatus() == PurchaseOrderStatus.CLOSED || po.getStatus() == PurchaseOrderStatus.CANCELLED) {
            throw new InvalidStateTransitionException("A purchase order that is " + po.getStatus().name().toLowerCase().replace('_', ' ') + " cannot be cancelled.");
        }
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setCancellationReason(reason);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "PURCHASE_ORDER_CANCELLED", "PurchaseOrder", po.getId(), null, reason);
        return detail(po);
    }

    @Transactional(readOnly = true)
    public PurchaseOrderDetail order(UUID id) {
        Scope scope = scopes.hospitalScope();
        return detail(orders.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Purchase order")));
    }

    @Transactional(readOnly = true)
    public PageResponse<PurchaseOrderResponse> orders(PurchaseOrderStatus status, UUID supplierId, String q, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<PurchaseOrder>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status),
                Specs.eq("supplier.id", supplierId), Specs.search(q, "poNumber"));
        return PageResponse.of(orders.findAll(spec, PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt"), "createdAt,desc")),
                orderMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public PageResponse<PurchaseRequisitionResponse> requisitions(RequisitionStatus status, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<PurchaseRequisition>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("status", status));
        return PageResponse.of(requisitions.findAll(spec, PageRequests.of(page, size, "createdAt,desc", Set.of("createdAt"), "createdAt,desc")),
                requisitionMapper::toResponse);
    }

    // ------------------------------------------------------------------ goods receipt

    @Transactional
    public PurchaseOrderDetail receive(UUID poId, GoodsReceiptRequest r) {
        Scope scope = scopes.hospitalScope();
        PurchaseOrder po = lockOrder(scope, poId);
        if (po.getStatus() != PurchaseOrderStatus.SENT && po.getStatus() != PurchaseOrderStatus.PARTIALLY_RECEIVED) {
            throw new InvalidStateTransitionException("Goods can be received only against a sent purchase order.");
        }
        Map<UUID, PurchaseOrderLine> lines = orderLines.findByPurchaseOrder_IdOrderByCreatedAtAsc(po.getId()).stream()
                .collect(Collectors.toMap(PurchaseOrderLine::getId, Function.identity()));
        GoodsReceipt grn = new GoodsReceipt();
        grn.setTenantId(scope.tenantId());
        grn.setHospitalId(scope.hospitalId());
        grn.setGrnNumber(numbers.next(scope.tenantId(), scope.hospitalId(), "GRN"));
        grn.setPurchaseOrder(po);
        grn.setSupplierInvoiceNumber(r.supplierInvoiceNumber().trim());
        grn.setSupplierInvoiceDate(r.supplierInvoiceDate());
        grn.setReceivedAt(Instant.now());
        grn.setReceivedBy(actor(scope));
        grn.setRemarks(r.remarks());
        receipts.saveAndFlush(grn); // uk_grn_supplier_invoice: the same supplier invoice cannot be received twice
        for (GrnLineRequest l : r.lines()) {
            PurchaseOrderLine line = lines.get(l.purchaseOrderLineId());
            if (line == null) {
                throw new ResourceNotFoundException("Purchase order line");
            }
            int pending = line.getQuantityOrdered() - line.getQuantityReceived();
            if (l.quantity() > pending) {
                throw new BusinessRuleException("RECEIPT_EXCEEDS_ORDER",
                        "Only " + pending + " unit(s) of " + line.getItem().getName() + " are pending on this order.");
            }
            InventoryItem item = line.getItem();
            if (item.isBatchTracked() && (l.batchNumber() == null || l.batchNumber().isBlank())) {
                throw new BusinessRuleException("BATCH_REQUIRED", item.getName() + " is batch-tracked; enter the batch number.");
            }
            if (l.expiryDate() != null && !l.expiryDate().isAfter(LocalDate.now())) {
                throw new BusinessRuleException("EXPIRED_GOODS", "Expired goods cannot be received (" + item.getName() + ").");
            }
            String batch = item.isBatchTracked() ? l.batchNumber().trim() : "NA";
            StockBalance b = balances.findByStore_IdAndItem_IdAndBatchNumber(po.getStore().getId(), item.getId(), batch).orElseGet(() -> {
                StockBalance nb = new StockBalance();
                nb.setTenantId(scope.tenantId());
                nb.setHospitalId(scope.hospitalId());
                nb.setStore(po.getStore());
                nb.setItem(item);
                nb.setBatchNumber(batch);
                nb.setExpiryDate(l.expiryDate());
                nb.setQuantity(0);
                nb.setUnitCost(line.getUnitPrice());
                return nb;
            });
            b.setQuantity(b.getQuantity() + l.quantity());
            b.setUnitCost(line.getUnitPrice());
            balances.save(b);
            movement(scope, b, MovementType.RECEIPT, l.quantity(), "GRN", grn.getId(), null, r.supplierInvoiceNumber());
            line.setQuantityReceived(line.getQuantityReceived() + l.quantity());
            item.setLastPurchasePrice(line.getUnitPrice());
        }
        boolean complete = lines.values().stream().allMatch(x -> x.getQuantityReceived() >= x.getQuantityOrdered());
        po.setStatus(complete ? PurchaseOrderStatus.RECEIVED : PurchaseOrderStatus.PARTIALLY_RECEIVED);
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.FINANCIAL, "GOODS_RECEIVED", "GoodsReceipt", grn.getId(), null,
                po.getPoNumber() + " / " + r.supplierInvoiceNumber());
        log.info("Goods received grn={} po={} complete={}", grn.getGrnNumber(), po.getPoNumber(), complete);
        return detail(po);
    }

    // ------------------------------------------------------------------ stock

    @Transactional
    public List<StockBalanceResponse> issue(IssueRequest r) {
        Scope scope = scopes.hospitalScope();
        InventoryStore store = store(scope, r.storeId());
        InventoryItem item = item(scope, r.itemId());
        departmentRefs.activeDepartment(scope, r.departmentId());
        int needed = r.quantity();
        List<StockBalance> touched = new ArrayList<>();
        LocalDate today = LocalDate.now();
        for (StockBalance b : balances.lockAvailableFefo(store.getId(), item.getId())) {
            if (b.getExpiryDate() != null && b.getExpiryDate().isBefore(today)) {
                continue;
            }
            int take = Math.min(needed, b.getQuantity());
            b.setQuantity(b.getQuantity() - take);
            movement(scope, b, MovementType.ISSUE, -take, "DEPARTMENT_ISSUE", null, r.departmentId(), r.purpose());
            touched.add(b);
            needed -= take;
            if (needed == 0) {
                break;
            }
        }
        if (needed > 0) {
            throw new ResourceUnavailableException("INSUFFICIENT_STOCK",
                    "Insufficient stock of " + item.getName() + " (short by " + needed + ").");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "STOCK_ISSUED", "InventoryItem", item.getId(), null,
                r.quantity() + " to department " + r.departmentId());
        if (alerts != null) {
            alerts.afterStockDecrease(scope, store, item);
        }
        return touched.stream().map(balanceMapper::toResponse).toList();
    }

    /**
     * Moves stock of an item between two active stores of this hospital, earliest expiry first, keeping batch
     * numbers, expiry and cost. Expired batches are not moved. {@code idempotencyKey} (optional) makes a retried
     * request return the first result without moving stock again.
     */
    @Transactional
    public TransferResult transfer(TransferRequest r, String idempotencyKey) {
        Scope scope = scopes.hospitalScope();
        UUID transferId = idempotencyKey == null || idempotencyKey.isBlank() ? UUID.randomUUID()
                : UUID.nameUUIDFromBytes(("inventory-transfer:" + scope.tenantId() + ":" + scope.hospitalId() + ":"
                        + idempotencyKey.trim()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        List<StockMovement> earlier = movements.findByTenantIdAndHospitalIdAndReferenceTypeAndReferenceId(
                scope.tenantId(), scope.hospitalId(), "TRANSFER", transferId);
        if (!earlier.isEmpty()) {
            return new TransferResult(transferId, earlier.stream().filter(m -> m.getMovementType() == MovementType.TRANSFER_IN)
                    .map(m -> balanceMapper.toResponse(m.getBalance())).toList());
        }
        if (r.sourceStoreId().equals(r.targetStoreId())) {
            throw new BusinessRuleException("SAME_STORE_TRANSFER", "Choose a different store to transfer the stock to.");
        }
        InventoryStore source = store(scope, r.sourceStoreId());
        InventoryStore target = store(scope, r.targetStoreId());
        InventoryItem item = item(scope, r.itemId());
        int needed = r.quantity();
        LocalDate today = LocalDate.now();
        List<StockBalanceResponse> destination = new ArrayList<>();
        for (StockBalance b : balances.lockAvailableFefo(source.getId(), item.getId())) {
            if (b.getExpiryDate() != null && b.getExpiryDate().isBefore(today)) {
                continue;
            }
            int take = Math.min(needed, b.getQuantity());
            StockBalance dest = balances.findByStore_IdAndItem_IdAndBatchNumber(target.getId(), item.getId(), b.getBatchNumber())
                    .orElse(null);
            if (dest == null) {
                dest = new StockBalance();
                dest.setTenantId(scope.tenantId());
                dest.setHospitalId(scope.hospitalId());
                dest.setStore(target);
                dest.setItem(item);
                dest.setBatchNumber(b.getBatchNumber());
                dest.setExpiryDate(b.getExpiryDate());
                dest.setUnitCost(b.getUnitCost());
                dest.setQuantity(0);
            } else if (!java.util.Objects.equals(dest.getExpiryDate(), b.getExpiryDate())) {
                throw new BusinessRuleException("BATCH_EXPIRY_MISMATCH", "Batch " + b.getBatchNumber() + " already exists in "
                        + target.getName() + " with a different expiry date.");
            }
            b.setQuantity(b.getQuantity() - take);
            dest.setQuantity(dest.getQuantity() + take);
            balances.save(dest);
            movement(scope, b, MovementType.TRANSFER_OUT, -take, "TRANSFER", transferId, null, r.reason());
            movement(scope, dest, MovementType.TRANSFER_IN, take, "TRANSFER", transferId, null, r.reason());
            destination.add(balanceMapper.toResponse(dest));
            needed -= take;
            if (needed == 0) {
                break;
            }
        }
        if (needed > 0) {
            throw new ResourceUnavailableException("INSUFFICIENT_STOCK",
                    "Only " + (r.quantity() - needed) + " usable units of " + item.getName() + " are in " + source.getName() + ".");
        }
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "STOCK_TRANSFERRED", "InventoryItem", item.getId(), null,
                r.quantity() + " from store " + source.getCode() + " to store " + target.getCode());
        log.info("Inventory stock transferred transferId={} item={} qty={}", transferId, item.getId(), r.quantity());
        if (alerts != null) {
            alerts.afterStockDecrease(scope, source, item);
        }
        return new TransferResult(transferId, destination);
    }

    @Transactional
    public StockBalanceResponse adjust(UUID balanceId, AdjustRequest r) {
        Scope scope = scopes.hospitalScope();
        StockBalance b = balances.findByIdAndTenantIdAndHospitalId(balanceId, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Stock balance"));
        if (r.quantityDelta() == 0 || b.getQuantity() + r.quantityDelta() < 0) {
            throw new BusinessRuleException("INVALID_ADJUSTMENT", "The adjustment must be non-zero and cannot make stock negative.");
        }
        b.setQuantity(b.getQuantity() + r.quantityDelta());
        movement(scope, b, r.quantityDelta() > 0 ? MovementType.ADJUSTMENT_IN : MovementType.ADJUSTMENT_OUT, r.quantityDelta(),
                "ADJUSTMENT", null, null, r.reason());
        audit.record(scope.tenantId(), scope.hospitalId(), AuditCategory.DATA_CHANGE, "STOCK_ADJUSTED", "StockBalance", b.getId(), null,
                r.quantityDelta() + ": " + r.reason());
        if (alerts != null && r.quantityDelta() < 0) {
            alerts.afterStockDecrease(scope, b.getStore(), b.getItem());
        }
        return balanceMapper.toResponse(b);
    }

    @Transactional(readOnly = true)
    public PageResponse<StockBalanceResponse> stock(UUID storeId, UUID itemId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        var spec = Specs.<StockBalance>all(Specs.hospital(scope.tenantId(), scope.hospitalId()), Specs.eq("store.id", storeId),
                Specs.eq("item.id", itemId));
        return PageResponse.of(balances.findAll(spec, PageRequests.of(page, size, "expiryDate,asc", Set.of("expiryDate", "quantity"), "expiryDate,asc")),
                balanceMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public com.tattvamedha.moms.common.api.PageResponse<ReorderAlert> reorderAlerts(UUID storeId, int page, int size) {
        Scope scope = scopes.hospitalScope();
        InventoryStore store = store(scope, storeId);
        var rows = balances.reorder(scope.tenantId(), scope.hospitalId(), store.getId(),
                org.springframework.data.domain.PageRequest.of(Math.max(page, 0), Math.min(Math.max(size, 1), com.tattvamedha.moms.common.api.PageRequests.MAX_LIST_PAGE_SIZE)));
        return com.tattvamedha.moms.common.api.PageResponse.of(rows, r -> new ReorderAlert(store.getId(), store.getName(), r.getItemId(), r.getItemCode(), r.getItemName(),
                r.getOnHand().longValue(), r.getReorderLevel().intValue(),
                r.getReorderQuantity() == null ? null : r.getReorderQuantity().intValue()));
    }

    // ------------------------------------------------------------------ helpers

    private void movement(Scope scope, StockBalance b, MovementType type, int qty, String refType, UUID refId, UUID department, String reason) {
        StockMovement m = new StockMovement();
        m.setTenantId(scope.tenantId());
        m.setHospitalId(scope.hospitalId());
        m.setBalance(b);
        m.setMovementType(type);
        m.setQuantity(qty);
        m.setBalanceAfter(b.getQuantity());
        m.setReferenceType(refType);
        m.setReferenceId(refId);
        m.setIssuedToDepartmentId(department);
        m.setReason(reason);
        m.setPerformedBy(actor(scope));
        movements.save(m);
    }

    private PurchaseOrderDetail detail(PurchaseOrder po) {
        return new PurchaseOrderDetail(orderMapper.toResponse(po),
                orderLines.findByPurchaseOrder_IdOrderByCreatedAtAsc(po.getId()).stream().map(orderLineMapper::toResponse).toList(),
                receipts.findByPurchaseOrder_IdOrderByReceivedAtAsc(po.getId()).stream().map(receiptMapper::toResponse).toList());
    }

    private PurchaseOrder lockOrder(Scope scope, UUID id) {
        return orders.lockById(id, scope.tenantId(), scope.hospitalId()).orElseThrow(() -> new ResourceNotFoundException("Purchase order"));
    }

    private InventoryStore store(Scope scope, UUID id) {
        InventoryStore s = stores.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Store"));
        if (s.getStatus() != MasterStatus.ACTIVE) {
            throw new BusinessRuleException("STORE_INACTIVE", "Store " + s.getName() + " is inactive.");
        }
        return s;
    }

    private InventoryItem item(Scope scope, UUID id) {
        InventoryItem i = items.findByIdAndTenantIdAndHospitalId(id, scope.tenantId(), scope.hospitalId())
                .orElseThrow(() -> new ResourceNotFoundException("Item"));
        if (i.getStatus() != MasterStatus.ACTIVE) {
            throw new BusinessRuleException("ITEM_INACTIVE", i.getName() + " is inactive.");
        }
        return i;
    }

    private static void uniqueItems(List<UUID> ids) {
        if (new HashSet<>(ids).size() != ids.size()) {
            throw new BusinessRuleException("DUPLICATE_ITEM", "Each item may appear only once.");
        }
    }

    private static UUID actor(Scope scope) {
        return scope.actor().staffId() != null ? scope.actor().staffId() : scope.actor().userId();
    }

    private static String joinNote(String remarks, String note) {
        return remarks == null || remarks.isBlank() ? note : remarks.trim() + " | " + note;
    }
}
