package com.tattvamedha.moms.records.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryRequest;
import com.tattvamedha.moms.records.dto.request.ProblemListEntryStatusRequest;
import com.tattvamedha.moms.records.dto.response.ProblemListEntryResponse;
import com.tattvamedha.moms.records.entity.enums.RecordStatus;
import java.util.UUID;

/** Business operations for Problem master data. */
public interface ProblemListEntryService {

    ProblemListEntryResponse create(ProblemListEntryRequest request);

    ProblemListEntryResponse get(UUID id);

    ProblemListEntryResponse update(UUID id, ProblemListEntryRequest request);

    PageResponse<ProblemListEntryResponse> list(UUID patientId, RecordStatus status, String q, int page, int size, String sort);

    ProblemListEntryResponse changeStatus(UUID id, ProblemListEntryStatusRequest request);
}
