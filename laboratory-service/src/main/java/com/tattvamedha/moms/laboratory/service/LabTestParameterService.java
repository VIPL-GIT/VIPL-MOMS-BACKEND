package com.tattvamedha.moms.laboratory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterRequest;
import com.tattvamedha.moms.laboratory.dto.request.LabTestParameterStatusRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestParameterResponse;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import java.util.UUID;

/** Business operations for Test parameter master data. */
public interface LabTestParameterService {

    LabTestParameterResponse create(LabTestParameterRequest request);

    LabTestParameterResponse get(UUID id);

    LabTestParameterResponse update(UUID id, LabTestParameterRequest request);

    PageResponse<LabTestParameterResponse> list(UUID testDefinitionId, MasterStatus status, String q, int page, int size, String sort);

    LabTestParameterResponse changeStatus(UUID id, LabTestParameterStatusRequest request);
}
