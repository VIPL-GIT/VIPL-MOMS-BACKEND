package com.tattvamedha.moms.inventory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.response.PurchaseOrderResponse;
import com.tattvamedha.moms.inventory.dto.response.PurchaseRequisitionResponse;
import com.tattvamedha.moms.inventory.dto.response.StockBalanceResponse;
import com.tattvamedha.moms.inventory.entity.enums.PurchaseOrderStatus;
import com.tattvamedha.moms.inventory.entity.enums.RequisitionStatus;
import com.tattvamedha.moms.inventory.service.ProcurementService;
import com.tattvamedha.moms.inventory.service.ProcurementService.AdjustRequest;
import com.tattvamedha.moms.inventory.service.ProcurementService.DecisionRequest;
import com.tattvamedha.moms.inventory.service.ProcurementService.GoodsReceiptRequest;
import com.tattvamedha.moms.inventory.service.ProcurementService.IssueRequest;
import com.tattvamedha.moms.inventory.service.ProcurementService.PurchaseOrderDetail;
import com.tattvamedha.moms.inventory.service.ProcurementService.PurchaseOrderRequest;
import com.tattvamedha.moms.inventory.service.ProcurementService.ReorderAlert;
import com.tattvamedha.moms.inventory.service.ProcurementService.RequisitionRequest;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory")
@Tag(name = "Procurement and stock")
@RequiredArgsConstructor
public class ProcurementController {

    private final ProcurementService service;

    public record ReasonRequest(@NotBlank String reason) {
    }

    @PostMapping("/requisitions")
    @PreAuthorize("hasAuthority('inventory.requisition.create')")
    public ResponseEntity<ApiResponse<PurchaseRequisitionResponse>> requisition(@Valid @RequestBody RequisitionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("REQUISITION_CREATED", "Requisition submitted", service.requisition(request)));
    }

    @GetMapping("/requisitions")
    @PreAuthorize("hasAuthority('inventory.read')")
    public ApiResponse<PageResponse<PurchaseRequisitionResponse>> requisitions(@RequestParam(required = false) RequisitionStatus status,
                                                                               @RequestParam(defaultValue = "0") int page,
                                                                               @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.requisitions(status, page, size));
    }

    @PostMapping("/requisitions/{id}/decision")
    @PreAuthorize("hasAuthority('inventory.procurement.approve')")
    public ApiResponse<PurchaseRequisitionResponse> decide(@PathVariable UUID id, @Valid @RequestBody DecisionRequest request) {
        return ApiResponse.ok("REQUISITION_DECIDED", "Decision recorded", service.decide(id, request));
    }

    @PostMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('inventory.procurement.manage')")
    public ResponseEntity<ApiResponse<PurchaseOrderDetail>> createOrder(@Valid @RequestBody PurchaseOrderRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("PURCHASE_ORDER_CREATED", "Purchase order drafted", service.createOrder(request)));
    }

    @GetMapping("/purchase-orders")
    @PreAuthorize("hasAuthority('inventory.read')")
    public ApiResponse<PageResponse<PurchaseOrderResponse>> orders(@RequestParam(required = false) PurchaseOrderStatus status,
                                                                   @RequestParam(required = false) UUID supplierId,
                                                                   @RequestParam(required = false) String q,
                                                                   @RequestParam(defaultValue = "0") int page,
                                                                   @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.orders(status, supplierId, q, page, size));
    }

    @GetMapping("/purchase-orders/{id}")
    @PreAuthorize("hasAuthority('inventory.read')")
    public ApiResponse<PurchaseOrderDetail> order(@PathVariable UUID id) {
        return ApiResponse.ok(service.order(id));
    }

    @PostMapping("/purchase-orders/{id}/approve")
    @PreAuthorize("hasAuthority('inventory.procurement.approve')")
    public ApiResponse<PurchaseOrderDetail> approve(@PathVariable UUID id) {
        return ApiResponse.ok("PURCHASE_ORDER_APPROVED", "Purchase order approved", service.approveOrder(id));
    }

    @PostMapping("/purchase-orders/{id}/send")
    @PreAuthorize("hasAuthority('inventory.procurement.manage')")
    public ApiResponse<PurchaseOrderDetail> send(@PathVariable UUID id) {
        return ApiResponse.ok("PURCHASE_ORDER_SENT", "Purchase order sent to supplier", service.sendOrder(id));
    }

    @PostMapping("/purchase-orders/{id}/cancel")
    @PreAuthorize("hasAuthority('inventory.procurement.manage')")
    public ApiResponse<PurchaseOrderDetail> cancel(@PathVariable UUID id, @Valid @RequestBody ReasonRequest request) {
        return ApiResponse.ok("PURCHASE_ORDER_CANCELLED", "Purchase order cancelled", service.cancelOrder(id, request.reason()));
    }

    @PostMapping("/purchase-orders/{id}/receipts")
    @PreAuthorize("hasAuthority('inventory.stock.receive')")
    public ResponseEntity<ApiResponse<PurchaseOrderDetail>> receive(@PathVariable UUID id, @Valid @RequestBody GoodsReceiptRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.created("GOODS_RECEIVED", "Goods received", service.receive(id, request)));
    }

    @PostMapping("/stock/issues")
    @PreAuthorize("hasAuthority('inventory.stock.issue')")
    public ApiResponse<List<StockBalanceResponse>> issue(@Valid @RequestBody IssueRequest request) {
        return ApiResponse.ok("STOCK_ISSUED", "Stock issued", service.issue(request));
    }

    @PostMapping("/stock/transfers")
    @PreAuthorize("hasAuthority('inventory.stock.issue')")
    public ApiResponse<ProcurementService.TransferResult> transfer(@Valid @RequestBody ProcurementService.TransferRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return ApiResponse.ok("STOCK_TRANSFERRED", "Stock transferred", service.transfer(request, idempotencyKey));
    }

    @PostMapping("/stock/{balanceId}/adjustments")
    @PreAuthorize("hasAuthority('inventory.stock.adjust')")
    public ApiResponse<StockBalanceResponse> adjust(@PathVariable UUID balanceId, @Valid @RequestBody AdjustRequest request) {
        return ApiResponse.ok("STOCK_ADJUSTED", "Stock adjusted", service.adjust(balanceId, request));
    }

    @GetMapping("/stock")
    @PreAuthorize("hasAuthority('inventory.read')")
    public ApiResponse<PageResponse<StockBalanceResponse>> stock(@RequestParam(required = false) UUID storeId,
                                                                 @RequestParam(required = false) UUID itemId,
                                                                 @RequestParam(defaultValue = "0") int page,
                                                                 @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.stock(storeId, itemId, page, size));
    }

    @GetMapping("/stock/reorder-alerts")
    @PreAuthorize("hasAuthority('inventory.read')")
    public ApiResponse<com.tattvamedha.moms.common.api.PageResponse<ReorderAlert>> reorder(@RequestParam UUID storeId,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.reorderAlerts(storeId, page, size));
    }
}
