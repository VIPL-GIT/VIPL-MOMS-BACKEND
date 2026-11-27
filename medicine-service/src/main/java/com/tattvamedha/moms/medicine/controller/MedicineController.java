package com.tattvamedha.moms.medicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.medicine.dto.request.MedicineRequest;
import com.tattvamedha.moms.medicine.dto.request.MedicineStatusRequest;
import com.tattvamedha.moms.medicine.dto.response.MedicineResponse;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;
import com.tattvamedha.moms.medicine.service.MedicineService;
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
@RequestMapping("/api/v1/medicines/medicines")
@Tag(name = "Medicine")
@RequiredArgsConstructor
public class MedicineController {

    private final MedicineService service;

    @PostMapping
    @Operation(summary = "Create medicine")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ResponseEntity<ApiResponse<MedicineResponse>> create(@Valid @RequestBody MedicineRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("MEDICINE_CREATED", "Medicine created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get medicine")
    @PreAuthorize("hasAnyAuthority('medicine.read', 'internal.service')")
    public ApiResponse<MedicineResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    /** Sets the picture to a file already uploaded for this medicine. */
    @PutMapping("/{id}/image")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<MedicineResponse> setImage(@PathVariable UUID id, @RequestBody ImageRequest request) {
        return ApiResponse.ok("MEDICINE_IMAGE_UPDATED", "Medicine image updated.", service.setImage(id, request.fileId()));
    }

    @org.springframework.web.bind.annotation.DeleteMapping("/{id}/image")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<MedicineResponse> removeImage(@PathVariable UUID id) {
        return ApiResponse.ok("MEDICINE_IMAGE_REMOVED", "Medicine image removed.", service.setImage(id, null));
    }

    public record ImageRequest(UUID fileId) {
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update medicine")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<MedicineResponse> update(@PathVariable UUID id, @Valid @RequestBody MedicineRequest request) {
        return ApiResponse.ok("MEDICINE_UPDATED", "Medicine updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search medicine records")
    @PreAuthorize("hasAnyAuthority('medicine.read', 'internal.service')")
    public ApiResponse<PageResponse<MedicineResponse>> list(
            @RequestParam(required = false) DosageForm dosageForm,
            @RequestParam(required = false) ScheduleCategory scheduleCategory,
            @RequestParam(required = false) MedicineStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(dosageForm, scheduleCategory, status, q, page, size, sort));
    }

    @PatchMapping("/{id}/status")
    @Operation(summary = "Change medicine status")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<MedicineResponse> changeStatus(@PathVariable UUID id, @Valid @RequestBody MedicineStatusRequest request) {
        return ApiResponse.ok("MEDICINE_STATUS_CHANGED", "Medicine status updated", service.changeStatus(id, request));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused medicine")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("MEDICINE_DELETED", "Medicine deleted successfully.", null);
    }
}
