package com.tattvamedha.moms.integration.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.integration.dto.request.ExternalSystemRequest;
import com.tattvamedha.moms.integration.dto.request.ExternalSystemStatusRequest;
import com.tattvamedha.moms.integration.dto.response.ExternalSystemResponse;
import com.tattvamedha.moms.integration.entity.enums.IntegrationStatus;
import com.tattvamedha.moms.integration.entity.enums.SystemType;
import java.util.UUID;

/** Business operations for External system master data. */
public interface ExternalSystemService {

    ExternalSystemResponse create(ExternalSystemRequest request);

    ExternalSystemResponse get(UUID id);

    ExternalSystemResponse update(UUID id, ExternalSystemRequest request);

    PageResponse<ExternalSystemResponse> list(SystemType systemType, IntegrationStatus status, String q, int page, int size, String sort);

    ExternalSystemResponse changeStatus(UUID id, ExternalSystemStatusRequest request);
}
