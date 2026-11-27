package com.tattvamedha.moms.pharmacy.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.request.StockPolicyRequest;

import com.tattvamedha.moms.pharmacy.dto.response.StockPolicyResponse;

import java.util.UUID;

/** Business operations for Reorder policy master data. */
public interface StockPolicyService {

    StockPolicyResponse create(StockPolicyRequest request);

    StockPolicyResponse get(UUID id);

    StockPolicyResponse update(UUID id, StockPolicyRequest request);

    PageResponse<StockPolicyResponse> list(UUID storeId, UUID medicineId, String q, int page, int size, String sort);
}
