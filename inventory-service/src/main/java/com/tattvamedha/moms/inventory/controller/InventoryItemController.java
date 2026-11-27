package com.tattvamedha.moms.inventory.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.inventory.dto.request.InventoryItemRequest;
import com.tattvamedha.moms.inventory.dto.request.InventoryItemStatusRequest;
import com.tattvamedha.moms.inventory.dto.response.InventoryItemResponse;
import com.tattvamedha.moms.inventory.entity.enums.ItemCategory;
import com.tattvamedha.moms.inventory.entity.enums.MasterStatus;
import com.tattvamedha.moms.inventory.service.InventoryItemService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/inventory/items")
@Tag(name = "Item")
@RequiredArgsConstructor
public class InventoryItemController {

    private final InventoryItemService service;
    private final com.tattvamedha.moms.inventory.service.impl.InventoryItemImageService images;

    public record ImageRequest(UUID fileId) {
    }

    @PutMapping("/{id}/image")
    @Operation(summary = "Set the item's picture (a file uploaded to the central file store for this item)")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<InventoryItemResponse> setImage(@PathVariable UUID id, @RequestBody ImageRequest request) {
        return ApiResponse.ok("INVENTORY_IMAGE_UPDATED", "Item picture updated", images.setImage(id, request.fileId()));
    }

    @DeleteMapping("/{id}/image")
    @Operation(summary = "Remove the item's picture")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<InventoryItemResponse> removeImage(@PathVariable UUID id) {
        return ApiResponse.ok("INVENTORY_IMAGE_REMOVED", "Item picture removed", images.setImage(id, null));
    }

    @PostMapping
    @Operation(summary = "Create item")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ResponseEntity<ApiResponse<InventoryItemResponse>> create(@Valid @RequestBody InventoryItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("INVENTORY_ITEM_CREATED", "Item created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get item")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<InventoryItemResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update item")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<InventoryItemResponse> update(@PathVariable UUID id, @Valid @RequestBody InventoryItemRequest request) {
        return ApiResponse.ok("INVENTORY_ITEM_UPDATED", "Item updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search item records")
    @PreAuthorize("hasAnyAuthority('inventory.read', 'internal.service')")
    public ApiResponse<PageResponse<InventoryItemResponse>> list(
            @RequestParam(required = false) ItemCategory category,
            @RequestParam(required = false) MasterStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(category, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change item status")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<InventoryItemResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody InventoryItemStatusRequest request) {
        return ApiResponse.ok("INVENTORY_ITEM_STATUS_CHANGED", "Item status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused inventory item")
    @PreAuthorize("hasAuthority('inventory.master.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("INVENTORY_ITEM_DELETED", "Inventory item deleted successfully.", null);
    }
}
