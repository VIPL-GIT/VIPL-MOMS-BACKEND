package com.tattvamedha.moms.appointment.controller;

import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleRequest;
import com.tattvamedha.moms.appointment.dto.request.DoctorScheduleStatusRequest;
import com.tattvamedha.moms.appointment.dto.request.ScheduleExceptionRequest;
import com.tattvamedha.moms.appointment.dto.response.DoctorScheduleResponse;
import com.tattvamedha.moms.appointment.dto.response.ScheduleExceptionResponse;
import com.tattvamedha.moms.appointment.service.ScheduleService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/appointments")
@Tag(name = "Doctor schedules")
@RequiredArgsConstructor
public class ScheduleController {

    private static final String MANAGE = "hasAuthority('appointment.schedule.manage')";
    private static final String READ = "hasAnyAuthority('appointment.read', 'internal.service')";

    private final ScheduleService service;

    @PostMapping("/schedules")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<DoctorScheduleResponse>> create(@Valid @RequestBody DoctorScheduleRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("DOCTOR_SCHEDULE_CREATED", "Doctor schedule created", service.create(request)));
    }

    @PutMapping("/schedules/{id}")
    @PreAuthorize(MANAGE)
    public ApiResponse<DoctorScheduleResponse> update(@PathVariable UUID id, @Valid @RequestBody DoctorScheduleRequest request) {
        return ApiResponse.ok("DOCTOR_SCHEDULE_UPDATED", "Doctor schedule updated", service.update(id, request));
    }

    @GetMapping("/schedules/{id}")
    @PreAuthorize(READ)
    public ApiResponse<DoctorScheduleResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @PatchMapping("/schedules/{id}/status")
    @PreAuthorize(MANAGE)
    public ApiResponse<DoctorScheduleResponse> status(@PathVariable UUID id, @Valid @RequestBody DoctorScheduleStatusRequest request) {
        return ApiResponse.ok("DOCTOR_SCHEDULE_STATUS_CHANGED", "Schedule status updated", service.changeStatus(id, request));
    }

    @GetMapping("/schedules")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<DoctorScheduleResponse>> list(@RequestParam(required = false) UUID doctorId,
                                                                  @RequestParam(required = false) UUID departmentId,
                                                                  @RequestParam(defaultValue = "0") int page,
                                                                  @RequestParam(defaultValue = "50") int size) {
        return ApiResponse.ok(service.list(doctorId, departmentId, page, size));
    }

    @PostMapping("/schedule-exceptions")
    @PreAuthorize(MANAGE)
    public ResponseEntity<ApiResponse<ScheduleExceptionResponse>> addException(@Valid @RequestBody ScheduleExceptionRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("SCHEDULE_EXCEPTION_CREATED", "Doctor unavailability recorded", service.addException(request)));
    }

    @DeleteMapping("/schedule-exceptions/{id}")
    @PreAuthorize(MANAGE)
    public ApiResponse<Void> cancelException(@PathVariable UUID id) {
        service.cancelException(id);
        return ApiResponse.ok("SCHEDULE_EXCEPTION_CANCELLED", "Unavailability removed", null);
    }

    @GetMapping("/schedule-exceptions")
    @PreAuthorize(READ)
    public ApiResponse<com.tattvamedha.moms.common.api.PageResponse<ScheduleExceptionResponse>> exceptions(
            @RequestParam UUID doctorId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.ok(service.exceptions(doctorId, from, to, page, size));
    }
}
