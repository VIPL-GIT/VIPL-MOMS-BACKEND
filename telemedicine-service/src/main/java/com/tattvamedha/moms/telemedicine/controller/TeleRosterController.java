package com.tattvamedha.moms.telemedicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.RosterRequest;
import com.tattvamedha.moms.telemedicine.dto.ReferralDtos.RosterResponse;
import com.tattvamedha.moms.telemedicine.service.TeleRosterService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** The working hospital's telemedicine duty roster (hubs). Managed like doctor schedules. */
@RestController
@RequestMapping("/api/v1/telemedicine/roster")
public class TeleRosterController {

    private static final String MANAGE = "hasAuthority('appointment.schedule.manage')";

    private final TeleRosterService service;

    public TeleRosterController(TeleRosterService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('appointment.read', 'treatment.read')")
    public ApiResponse<List<RosterResponse>> list() {
        return ApiResponse.ok(service.list());
    }

    @PostMapping
    @PreAuthorize(MANAGE)
    public ApiResponse<RosterResponse> create(@Valid @RequestBody RosterRequest r) {
        return ApiResponse.ok("TELE_ROSTER_ADDED", "Added to the telemedicine roster.", service.create(r));
    }

    @PutMapping("/{id}")
    @PreAuthorize(MANAGE)
    public ApiResponse<RosterResponse> update(@PathVariable UUID id, @Valid @RequestBody RosterRequest r) {
        return ApiResponse.ok("TELE_ROSTER_UPDATED", "Roster updated.", service.update(id, r));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(MANAGE)
    public ApiResponse<Void> delete(@PathVariable UUID id) {
        service.delete(id);
        return ApiResponse.ok("TELE_ROSTER_REMOVED", "Removed from the roster.", null);
    }
}
