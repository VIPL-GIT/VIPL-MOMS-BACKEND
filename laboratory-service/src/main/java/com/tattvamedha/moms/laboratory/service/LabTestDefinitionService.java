package com.tattvamedha.moms.laboratory.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionRequest;
import com.tattvamedha.moms.laboratory.dto.request.LabTestDefinitionStatusRequest;
import com.tattvamedha.moms.laboratory.dto.response.LabTestDefinitionResponse;
import com.tattvamedha.moms.laboratory.entity.enums.LabSection;
import com.tattvamedha.moms.laboratory.entity.enums.MasterStatus;
import java.util.UUID;

/** Business operations for Lab test master data. */
public interface LabTestDefinitionService {

    LabTestDefinitionResponse create(LabTestDefinitionRequest request);

    LabTestDefinitionResponse get(UUID id);

    LabTestDefinitionResponse update(UUID id, LabTestDefinitionRequest request);

    PageResponse<LabTestDefinitionResponse> list(LabSection section, UUID serviceId, MasterStatus status, String q, int page, int size, String sort);

    LabTestDefinitionResponse changeStatus(UUID id, LabTestDefinitionStatusRequest request);
}
