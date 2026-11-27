package com.tattvamedha.moms.records.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.PatientAllergyRequest;
import com.tattvamedha.moms.records.dto.request.PatientAllergyStatusRequest;
import com.tattvamedha.moms.records.dto.response.PatientAllergyResponse;
import com.tattvamedha.moms.records.entity.enums.AllergyCategory;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import java.util.UUID;

/** Business operations for Allergy master data. */
public interface PatientAllergyService {

    PatientAllergyResponse create(PatientAllergyRequest request);

    PatientAllergyResponse get(UUID id);

    PatientAllergyResponse update(UUID id, PatientAllergyRequest request);

    PageResponse<PatientAllergyResponse> list(UUID patientId, AllergyCategory category, RecordStatus status, String q, int page, int size, String sort);

    PatientAllergyResponse changeStatus(UUID id, PatientAllergyStatusRequest request);
}
