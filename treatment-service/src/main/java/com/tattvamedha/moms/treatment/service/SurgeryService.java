package com.tattvamedha.moms.treatment.service;

import com.tattvamedha.moms.common.api.PageResponse;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.CompleteSurgeryRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.PreOpChecklistRequest;
import com.tattvamedha.moms.treatment.dto.ClinicalDtos.ScheduleSurgeryRequest;
import com.tattvamedha.moms.treatment.dto.response.SurgeryBookingResponse;
import com.tattvamedha.moms.treatment.entity.enums.SurgeryStatus;
import java.time.LocalDate;
import java.util.UUID;

/** Operation-theatre scheduling and the peri-operative workflow (Flow K). */
public interface SurgeryService {

    SurgeryBookingResponse schedule(ScheduleSurgeryRequest request);

    SurgeryBookingResponse get(UUID id);

    PageResponse<SurgeryBookingResponse> list(LocalDate date, String theatreName, SurgeryStatus status, UUID patientId, int page, int size);

    SurgeryBookingResponse preOpClearance(UUID id, PreOpChecklistRequest request);

    SurgeryBookingResponse start(UUID id);

    SurgeryBookingResponse complete(UUID id, CompleteSurgeryRequest request);

    SurgeryBookingResponse cancel(UUID id, String reason);
}
