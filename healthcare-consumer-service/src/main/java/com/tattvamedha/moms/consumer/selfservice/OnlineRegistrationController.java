package com.tattvamedha.moms.consumer.selfservice;

import com.tattvamedha.moms.common.api.ApiResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Booking from public discovery: who the appointment is for, and a first record at a new organisation. */
@RestController
public class OnlineRegistrationController {

    private final OnlineRegistrationService service;

    public OnlineRegistrationController(OnlineRegistrationService service) {
        this.service = service;
    }

    @GetMapping("/api/v1/healthcare-consumers/me/booking-context")
    @PreAuthorize("hasAuthority('patient.self.read')")
    public ApiResponse<Map<String, Object>> context(@RequestParam UUID hospitalId) {
        return ApiResponse.ok(service.bookingContext(hospitalId));
    }

    @PostMapping("/api/v1/healthcare-consumers/me/organisations/register")
    @PreAuthorize("hasAuthority('patient.self.link')")
    public ApiResponse<PatientAppLinkService.LinkedPatient> register(@RequestBody OnlineRegistrationService.RegisterRequest body) {
        return ApiResponse.ok("PATIENT_REGISTERED_ONLINE", "Your record with this hospital is ready.", service.register(body));
    }
}
