package com.tattvamedha.moms.records.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.ClinicalAlertRequest;
import com.tattvamedha.moms.records.dto.request.ClinicalAlertStatusRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalAlertResponse;
import com.tattvamedha.moms.records.entity.enums.AlertType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import java.util.UUID;

/** Business operations for Clinical alert master data. */
public interface ClinicalAlertService {

    ClinicalAlertResponse create(ClinicalAlertRequest request);

    ClinicalAlertResponse get(UUID id);

    ClinicalAlertResponse update(UUID id, ClinicalAlertRequest request);

    PageResponse<ClinicalAlertResponse> list(UUID patientId, AlertType alertType, RecordStatus status, String q, int page, int size, String sort);

    ClinicalAlertResponse changeStatus(UUID id, ClinicalAlertStatusRequest request);
}
