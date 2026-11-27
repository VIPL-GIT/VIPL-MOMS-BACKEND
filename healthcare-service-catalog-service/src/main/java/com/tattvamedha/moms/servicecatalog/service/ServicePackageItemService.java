package com.tattvamedha.moms.servicecatalog.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageItemRequest;

import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageItemResponse;

import java.util.UUID;

/** Business operations for Package item master data. */
public interface ServicePackageItemService {

    ServicePackageItemResponse create(ServicePackageItemRequest request);

    ServicePackageItemResponse get(UUID id);

    ServicePackageItemResponse update(UUID id, ServicePackageItemRequest request);

    /** Removes an item from its package (nothing else references package items). */
    void delete(UUID id);

    PageResponse<ServicePackageItemResponse> list(UUID servicePackageId, String q, int page, int size, String sort);
}
