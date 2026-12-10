package com.tattvamedha.moms.telemedicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.PatientSessionResponse;
import com.tattvamedha.moms.telemedicine.service.PatientTeleService;
import com.tattvamedha.moms.telemedicine.video.JoinTicket;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.UUID;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** MOMS Patient app: the account's teleconsultations and joining them. */
@RestController
@RequestMapping("/api/v1/telemedicine/me")
@Tag(name = "Teleconsultation (patient app)")
public class PatientTeleController {

    private final PatientTeleService service;

    public PatientTeleController(PatientTeleService service) {
        this.service = service;
    }

    @GetMapping("/sessions")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<List<PatientSessionResponse>> mine(@RequestParam(required = false) UUID patientId) {
        return ApiResponse.ok(service.mine(patientId));
    }

    @GetMapping("/appointments/{appointmentId}")
    @Operation(summary = "The teleconsultation of one of my appointments")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<PatientSessionResponse> forAppointment(@PathVariable UUID appointmentId, @RequestParam UUID hospitalId) {
        return ApiResponse.ok(service.forAppointment(hospitalId, appointmentId));
    }

    @PostMapping("/appointments/{appointmentId}/join")
    @Operation(summary = "Join my teleconsultation (counts as patient-initiated consent)")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ResponseEntity<ApiResponse<JoinTicket>> join(@PathVariable UUID appointmentId, @RequestParam UUID hospitalId) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(ApiResponse.ok(service.join(hospitalId, appointmentId)));
    }
}
