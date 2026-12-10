package com.tattvamedha.moms.telemedicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.CancelSessionRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.ConsentRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.EndSessionRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.ModeRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.OpenSessionRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.SessionEventResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.ServicePackageRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.SessionResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.StaffJoinRequest;
import com.tattvamedha.moms.telemedicine.entity.enums.SessionStatus;
import com.tattvamedha.moms.telemedicine.service.TeleSessionService;
import com.tattvamedha.moms.telemedicine.video.JoinTicket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/**
 * Teleconsultation sessions (staff). Permissions reuse the OPD catalogue: a teleconsultation is an OPD visit held
 * over video, so whoever may see, book, consult or cancel appointments may do the same here.
 */
@RestController
@RequestMapping("/api/v1/telemedicine/sessions")
@Tag(name = "Teleconsultation sessions")
public class TeleSessionController {

    private static final String READ = "hasAnyAuthority('appointment.read', 'internal.service')";

    private final TeleSessionService service;

    public TeleSessionController(TeleSessionService service) {
        this.service = service;
    }

    @PostMapping
    @Operation(summary = "Open (or return) the teleconsultation of a TELECONSULTATION appointment")
    @PreAuthorize("hasAnyAuthority('appointment.book', 'appointment.checkin', 'appointment.consult')")
    public ApiResponse<SessionResponse> open(@Valid @RequestBody OpenSessionRequest r) {
        return ApiResponse.ok("TELE_SESSION_READY", "Teleconsultation is ready.", service.open(r.appointmentId(), r.mode()));
    }

    @GetMapping
    @Operation(summary = "Teleconsultations of a day at the current hospital")
    @PreAuthorize(READ)
    public ApiResponse<List<SessionResponse>> day(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) UUID doctorId,
            @RequestParam(required = false) SessionStatus status) {
        return ApiResponse.ok(service.day(date, doctorId, status));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ApiResponse<SessionResponse> get(@PathVariable UUID id) {
        return ApiResponse.ok(service.get(id));
    }

    @GetMapping("/by-appointment/{appointmentId}")
    @PreAuthorize(READ)
    public ApiResponse<SessionResponse> byAppointment(@PathVariable UUID appointmentId) {
        return ApiResponse.ok(service.byAppointment(appointmentId));
    }

    @GetMapping("/{id}/events")
    @Operation(summary = "Activity log of a teleconsultation")
    @PreAuthorize(READ)
    public ApiResponse<List<SessionEventResponse>> events(@PathVariable UUID id) {
        return ApiResponse.ok(service.events(id));
    }

    @PostMapping("/{id}/consent")
    @Operation(summary = "Record the patient's consent (verbal, written or electronic)")
    @PreAuthorize("hasAnyAuthority('appointment.checkin', 'appointment.consult')")
    public ApiResponse<SessionResponse> consent(@PathVariable UUID id, @Valid @RequestBody ConsentRequest r) {
        return ApiResponse.ok("TELE_CONSENT_RECORDED", "Consent recorded.", service.recordConsent(id, r.mode()));
    }

    /** The answer carries a personal, short-lived room token: never cached. */
    @PostMapping("/{id}/join")
    @Operation(summary = "Enter the video room as the doctor or as the health worker with the patient")
    @PreAuthorize("hasAnyAuthority('appointment.consult', 'appointment.checkin')")
    public ResponseEntity<ApiResponse<JoinTicket>> join(@PathVariable UUID id, @RequestBody(required = false) StaffJoinRequest r) {
        JoinTicket ticket = service.staffJoin(id, r == null ? null : r.role(), r == null ? null : r.audioOnly());
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(ticket));
    }

    @PatchMapping("/{id}/service-package")
    @Operation(summary = "Tag the Ayushman Arogya Mandir service package (AAM reporting)")
    @PreAuthorize("hasAnyAuthority('appointment.consult', 'appointment.checkin')")
    public ApiResponse<SessionResponse> servicePackage(@PathVariable UUID id, @RequestBody ServicePackageRequest r) {
        return ApiResponse.ok("TELE_SERVICE_PACKAGE_TAGGED", "Service package saved.", service.tagServicePackage(id, r.servicePackage()));
    }

    @PatchMapping("/{id}/mode")
    @Operation(summary = "Switch between video and audio-only")
    @PreAuthorize("hasAnyAuthority('appointment.consult', 'appointment.checkin')")
    public ApiResponse<SessionResponse> mode(@PathVariable UUID id, @Valid @RequestBody ModeRequest r) {
        return ApiResponse.ok("TELE_MODE_CHANGED", "Consultation mode changed.", service.changeMode(id, r.mode()));
    }

    @PostMapping("/{id}/end")
    @PreAuthorize("hasAuthority('appointment.consult')")
    public ApiResponse<SessionResponse> end(@PathVariable UUID id, @Valid @RequestBody(required = false) EndSessionRequest r) {
        return ApiResponse.ok("TELE_SESSION_ENDED", "Teleconsultation ended.", service.end(id, r == null ? null : r.note()));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAnyAuthority('appointment.cancel', 'appointment.consult')")
    public ApiResponse<SessionResponse> cancel(@PathVariable UUID id, @Valid @RequestBody CancelSessionRequest r) {
        return ApiResponse.ok("TELE_SESSION_CANCELLED", "Teleconsultation cancelled.", service.cancel(id, r.reason()));
    }
}
