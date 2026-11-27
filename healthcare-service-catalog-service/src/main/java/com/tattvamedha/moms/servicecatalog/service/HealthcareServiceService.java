package com.tattvamedha.moms.servicecatalog.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceRequest;
import com.tattvamedha.moms.servicecatalog.dto.request.HealthcareServiceStatusRequest;
import com.tattvamedha.moms.servicecatalog.dto.response.HealthcareServiceResponse;
import com.tattvamedha.moms.servicecatalog.entity.enums.CatalogStatus;
import com.tattvamedha.moms.servicecatalog.entity.enums.ServiceType;
import java.util.UUID;

/** Business operations for Healthcare service master data. */
public interface HealthcareServiceService {

    HealthcareServiceResponse create(HealthcareServiceRequest request);

    HealthcareServiceResponse get(UUID id);

    HealthcareServiceResponse update(UUID id, HealthcareServiceRequest request);

    PageResponse<HealthcareServiceResponse> list(ServiceType serviceType, UUID categoryId, UUID departmentId, CatalogStatus status, String q, int page, int size, String sort);

    HealthcareServiceResponse changeStatus(UUID id, HealthcareServiceStatusRequest request);

    /** Permanently deletes an inactive, unused healthcare service; blocked with a clear message when anything still uses it. */
    void delete(UUID id);
}
