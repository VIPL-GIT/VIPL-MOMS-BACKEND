package com.tattvamedha.moms.admission.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.admission.dto.request.WardRequest;
import com.tattvamedha.moms.admission.dto.request.WardStatusRequest;
import com.tattvamedha.moms.admission.dto.response.WardResponse;
import com.tattvamedha.moms.admission.entity.enums.WardStatus;
import com.tattvamedha.moms.admission.entity.enums.WardType;
import java.util.UUID;

/** Business operations for Ward master data. */
public interface WardService {

    WardResponse create(WardRequest request);

    WardResponse get(UUID id);

    WardResponse update(UUID id, WardRequest request);

    PageResponse<WardResponse> list(WardType wardType, WardStatus status, String q, int page, int size, String sort);

    WardResponse changeStatus(UUID id, WardStatusRequest request);
}
