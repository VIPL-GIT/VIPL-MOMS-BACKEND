package com.tattvamedha.moms.pharmacy.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreRequest;
import com.tattvamedha.moms.pharmacy.dto.request.PharmacyStoreStatusRequest;
import com.tattvamedha.moms.pharmacy.dto.response.PharmacyStoreResponse;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreStatus;
import com.tattvamedha.moms.pharmacy.entity.enums.StoreType;
import java.util.UUID;

/** Business operations for Pharmacy store master data. */
public interface PharmacyStoreService {

    PharmacyStoreResponse create(PharmacyStoreRequest request);

    PharmacyStoreResponse get(UUID id);

    PharmacyStoreResponse update(UUID id, PharmacyStoreRequest request);

    PageResponse<PharmacyStoreResponse> list(StoreType storeType, StoreStatus status, String q, int page, int size, String sort);

    PharmacyStoreResponse changeStatus(UUID id, PharmacyStoreStatusRequest request);
}
