package com.tattvamedha.moms.medicine.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.medicine.dto.request.MedicineRequest;
import com.tattvamedha.moms.medicine.dto.request.MedicineStatusRequest;
import com.tattvamedha.moms.medicine.dto.response.MedicineResponse;
import com.tattvamedha.moms.medicine.entity.enums.DosageForm;
import com.tattvamedha.moms.medicine.entity.enums.MedicineStatus;
import com.tattvamedha.moms.medicine.entity.enums.ScheduleCategory;
import java.util.UUID;

/** Business operations for Medicine master data. */
public interface MedicineService {

    MedicineResponse create(MedicineRequest request);

    MedicineResponse get(UUID id);

    MedicineResponse update(UUID id, MedicineRequest request);

    /** Sets (fileId) or removes (null) the medicine's picture; the previous one is retired in the file store. */
    MedicineResponse setImage(UUID id, UUID fileId);

    PageResponse<MedicineResponse> list(DosageForm dosageForm, ScheduleCategory scheduleCategory, MedicineStatus status, String q, int page, int size, String sort);

    MedicineResponse changeStatus(UUID id, MedicineStatusRequest request);

    /** Permanently deletes an inactive, unused medicine; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}
