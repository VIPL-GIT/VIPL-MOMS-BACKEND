package com.tattvamedha.moms.servicecatalog.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.ServiceCategoryStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServiceCategoryResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import java.util.UUID;

/** Business operations for Service category master data. */
public interface ServiceCategoryService {

    ServiceCategoryResponse create(ServiceCategoryRequest request);

    ServiceCategoryResponse get(UUID id);

    ServiceCategoryResponse update(UUID id, ServiceCategoryRequest request);

    PageResponse<ServiceCategoryResponse> list(CatalogStatus status, String q, int page, int size, String sort);

    ServiceCategoryResponse changeStatus(UUID id, ServiceCategoryStatusRequest request);

    /** Permanently deletes an inactive, unused service category; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}
