package com.tattvamedha.moms.appointment.controller;

import com.tattvamedha.moms.appointment.dto.AppointmentDtos.Availability;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.AvailableDoctor;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.BookAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.CancelAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.EncounterLinkEvent;
import com.tattvamedha.moms.appointment.dto.AppointmentDtos.RescheduleAppointmentRequest;
import com.tattvamedha.moms.appointment.dto.response.AppointmentResponse;
import com.tattvamedha.moms.appointment.entity.enums.AppointmentStatus;
import com.tattvamedha.moms.appointment.service.AppointmentService;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.api.PageResponse;
import io.swagger.v3.oas.annotations.Operation;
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
@Tag(name = "Appointments")
@RequiredArgsConstructor
public class AppointmentController {

    private static final String READ = "hasAnyAuthority('appointment.read', 'internal.service')";

    private final AppointmentService service;

    @GetMapping("/available-doctors")
    @Operation(summary = "Doctors with OPD schedules (optionally for a department / date)")
    @PreAuthorize(READ)
    public ApiResponse<List<AvailableDoctor>> doctors(@RequestParam(required = false) UUID departmentId,
                                                      @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(service.availableDoctors(departmentId, date));
    }

    @GetMapping("/availability")
    @Operation(summary = "Slot-level availability of a doctor on a date")
    @PreAuthorize(READ)
    public ApiResponse<List<Availability>> availability(@RequestParam UUID doctorId,
                                                        @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(service.availability(doctorId, date));
    }

    @PostMapping("/appointments")
    @Operation(summary = "Book an appointment")
    @PreAuthorize("hasAuthority('appointment.book')")
    public ResponseEntity<ApiResponse<AppointmentResponse>> book(@Valid @RequestBody BookAppointmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.created("APPOINTMENT_CREATED", "Appointment booked successfully", service.book(request)));
    }

    @GetMapping("/appointments/{id}")
    @PreAuthorize(READ)
    public ApiResponse<AppointmentResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/appointments")
    @PreAuthorize(READ)
    public ApiResponse<PageResponse<AppointmentResponse>> list(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID doctorId,
            @RequestParam(required = false) UUID departmentId,
            @RequestParam(required = false) UUID patientId,
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String sort) {
        return ApiResponse.ok(service.list(date, doctorId, departmentId, patientId, status, q, page, size, sort));
    }

    @GetMapping("/queue")
    @Operation(summary = "Today's OPD queue for a doctor (checked-in and in consultation)")
    @PreAuthorize(READ)
    public ApiResponse<List<AppointmentResponse>> queue(@RequestParam UUID doctorId,
                                                        @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(service.queue(doctorId, date));
    }

    @PostMapping("/appointments/{id}/check-in")
    @PreAuthorize("hasAuthority('appointment.checkin')")
    public ApiResponse<AppointmentResponse> checkIn(@PathVariable UUID id) {
        return ApiResponse.ok("APPOINTMENT_CHECKED_IN", "Patient checked in", service.checkIn(id));
    }

    @PostMapping("/appointments/{id}/start")
    @PreAuthorize("hasAuthority('appointment.consult')")
    public ApiResponse<AppointmentResponse> start(@PathVariable UUID id) {
        return ApiResponse.ok("CONSULTATION_STARTED", "Consultation started", service.startConsultation(id));
    }

    @PostMapping("/appointments/{id}/complete")
    @PreAuthorize("hasAuthority('appointment.consult')")
    public ApiResponse<AppointmentResponse> complete(@PathVariable UUID id) {
        return ApiResponse.ok("APPOINTMENT_COMPLETED", "Appointment completed", service.complete(id));
    }

    @PostMapping("/appointments/{id}/cancel")
    @PreAuthorize("hasAuthority('appointment.cancel')")
    public ApiResponse<AppointmentResponse> cancel(@PathVariable UUID id, @Valid @RequestBody CancelAppointmentRequest request) {
        return ApiResponse.ok("APPOINTMENT_CANCELLED", "Appointment cancelled", service.cancel(id, request));
    }

    @PostMapping("/appointments/{id}/no-show")
    @PreAuthorize("hasAuthority('appointment.noshow')")
    public ApiResponse<AppointmentResponse> noShow(@PathVariable UUID id) {
        return ApiResponse.ok("APPOINTMENT_NO_SHOW", "Marked as no-show", service.markNoShow(id));
    }

    @PostMapping("/appointments/{id}/reschedule")
    @PreAuthorize("hasAuthority('appointment.reschedule')")
    public ApiResponse<AppointmentResponse> reschedule(@PathVariable UUID id, @Valid @RequestBody RescheduleAppointmentRequest request) {
        return ApiResponse.ok("APPOINTMENT_RESCHEDULED", "Appointment rescheduled", service.reschedule(id, request));
    }

    // ------------------------------------------------------------------ internal events (outbox deliveries)

    @PostMapping("/internal/encounter-started")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> encounterStarted(@Valid @RequestBody EncounterLinkEvent event,
                                              @RequestHeader("Idempotency-Key") String key) {
        service.encounterStarted(event, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }

    @PostMapping("/internal/patient-details")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Integer> patientDetailsChanged(
            @Valid @RequestBody com.tattvamedha.moms.appointment.dto.AppointmentDtos.PatientDetailsChangedEvent event) {
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", service.patientDetailsChanged(event));
    }

    @PostMapping("/internal/encounter-completed")
    @PreAuthorize("hasAuthority('internal.service')")
    public ApiResponse<Void> encounterCompleted(@Valid @RequestBody EncounterLinkEvent event,
                                                @RequestHeader("Idempotency-Key") String key) {
        service.encounterCompleted(event, key);
        return ApiResponse.ok("EVENT_ACCEPTED", "Accepted", null);
    }
}
