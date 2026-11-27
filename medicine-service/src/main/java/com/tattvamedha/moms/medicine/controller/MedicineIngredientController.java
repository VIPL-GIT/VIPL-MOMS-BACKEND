package com.tattvamedha.moms.medicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.medicine.dto.request.MedicineIngredientRequest;

import com.tattvamedha.moms.medicine.dto.response.MedicineIngredientResponse;

import com.tattvamedha.moms.medicine.service.MedicineIngredientService;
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
@RequestMapping("/api/v1/medicines/ingredients")
@Tag(name = "Medicine ingredient")
@RequiredArgsConstructor
public class MedicineIngredientController {

    private final MedicineIngredientService service;

    @PostMapping
    @Operation(summary = "Create medicine ingredient")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ResponseEntity<ApiResponse<MedicineIngredientResponse>> create(@Valid @RequestBody MedicineIngredientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("MEDICINE_INGREDIENT_CREATED", "Medicine ingredient created successfully", service.create(request)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get medicine ingredient")
    @PreAuthorize("hasAnyAuthority('medicine.read', 'internal.service')")
    public ApiResponse<MedicineIngredientResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PutMapping("/{id}")
    @Operation(summary = "Update medicine ingredient")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<MedicineIngredientResponse> update(@PathVariable UUID id, @Valid @RequestBody MedicineIngredientRequest request) {
        return ApiResponse.ok("MEDICINE_INGREDIENT_UPDATED", "Medicine ingredient updated successfully", service.update(id, request));
    }

    @GetMapping
    @Operation(summary = "Search medicine ingredient records")
    @PreAuthorize("hasAnyAuthority('medicine.read', 'internal.service')")
    public ApiResponse<PageResponse<MedicineIngredientResponse>> list(
            @RequestParam(required = false) UUID medicineId,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(medicineId, q, page, size, sort));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Permanently delete an inactive, unused medicine ingredient")
    @PreAuthorize("hasAuthority('medicine.manage')")
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("MEDICINE_INGREDIENT_DELETED", "Medicine ingredient deleted successfully.", null);
    }
}
