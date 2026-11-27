package com.tattvamedha.moms.servicecatalog.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.ServicePackageStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.ServicePackageResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import java.util.UUID;

/** Business operations for Service package master data. */
public interface ServicePackageService {

    ServicePackageResponse create(ServicePackageRequest request);

    ServicePackageResponse get(UUID id);

    ServicePackageResponse update(UUID id, ServicePackageRequest request);

    PageResponse<ServicePackageResponse> list(CatalogStatus status, String q, int page, int size, String sort);

    ServicePackageResponse changeStatus(UUID id, ServicePackageStatusRequest request);
}
