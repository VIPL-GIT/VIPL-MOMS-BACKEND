package com.tattvamedha.moms.radiology.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationRequest;
import com.tattvamedha.moms.radiology.dto.request.ImagingExaminationStatusRequest;
import com.tattvamedha.moms.radiology.dto.response.ImagingExaminationResponse;
import com.tattvamedha.moms.radiology.entity.enums.MasterStatus;
import com.tattvamedha.moms.radiology.entity.enums.Modality;
import java.util.UUID;

/** Business operations for Imaging examination master data. */
public interface ImagingExaminationService {

    ImagingExaminationResponse create(ImagingExaminationRequest request);

    ImagingExaminationResponse get(UUID id);

    ImagingExaminationResponse update(UUID id, ImagingExaminationRequest request);

    PageResponse<ImagingExaminationResponse> list(Modality modality, UUID serviceId, MasterStatus status, String q, int page, int size, String sort);

    ImagingExaminationResponse changeStatus(UUID id, ImagingExaminationStatusRequest request);
}
