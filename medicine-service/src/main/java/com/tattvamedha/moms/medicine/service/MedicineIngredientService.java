package com.tattvamedha.moms.medicine.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.medicine.dto.request.MedicineIngredientRequest;

import com.tattvamedha.moms.medicine.dto.response.MedicineIngredientResponse;

import java.util.UUID;

/** Business operations for Medicine ingredient master data. */
public interface MedicineIngredientService {

    MedicineIngredientResponse create(MedicineIngredientRequest request);

    MedicineIngredientResponse get(UUID id);

    MedicineIngredientResponse update(UUID id, MedicineIngredientRequest request);

    PageResponse<MedicineIngredientResponse> list(UUID medicineId, String q, int page, int size, String sort);

    /** Permanently deletes an inactive, unused medicine ingredient; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}
