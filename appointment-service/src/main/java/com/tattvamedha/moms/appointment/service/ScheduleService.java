package com.tattvamedha.moms.appointment.service;

import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleRequest;
import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleStatusRequest;
import com.tattvamedha.moms.appointment.dto.request.ScheduleExceptionRequest;
import com.tattvamedha.moms.appointment.dto.response.DoctorScheduleResponse;
import com.tattvamedha.moms.appointment.dto.response.ScheduleExceptionResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Doctor duty schedules (OPD availability) and their exceptions. */
public interface ScheduleService {

    DoctorScheduleResponse create(DoctorScheduleRequest request);

    DoctorScheduleResponse update(UUID id, DoctorScheduleRequest request);

    DoctorScheduleResponse get(UUID id);

    DoctorScheduleResponse changeStatus(UUID id, DoctorScheduleStatusRequest request);

    PageResponse<DoctorScheduleResponse> list(UUID doctorId, UUID departmentId, int page, int size);

    ScheduleExceptionResponse addException(ScheduleExceptionRequest request);

    void cancelException(UUID id);

    com.tattvamedha.moms.common.api.PageResponse<ScheduleExceptionResponse> exceptions(UUID doctorId, LocalDate from, LocalDate to, int page, int size);
}
