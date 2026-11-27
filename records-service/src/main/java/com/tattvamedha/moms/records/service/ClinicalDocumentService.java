package com.tattvamedha.moms.records.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentRequest;
import com.tattvamedha.moms.records.dto.request.ClinicalDocumentStatusRequest;
import com.tattvamedha.moms.records.dto.response.ClinicalDocumentResponse;
import com.tattvamedha.moms.records.entity.enums.DocumentType;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import java.util.UUID;

/** Business operations for Clinical document master data. */
public interface ClinicalDocumentService {

    ClinicalDocumentResponse create(ClinicalDocumentRequest request);

    ClinicalDocumentResponse get(UUID id);

    ClinicalDocumentResponse update(UUID id, ClinicalDocumentRequest request);

    PageResponse<ClinicalDocumentResponse> list(UUID patientId, DocumentType documentType, UUID encounterId, RecordStatus status, String q, int page, int size, String sort);

    ClinicalDocumentResponse changeStatus(UUID id, ClinicalDocumentStatusRequest request);
}
