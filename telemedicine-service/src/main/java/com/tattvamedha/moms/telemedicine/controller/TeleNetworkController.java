package com.tattvamedha.moms.telemedicine.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.DashboardResponse;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.FacilityRequest;
import com.tattvamedha.moms.telemedicine.dto.TeleDtos.FacilityResponse;
import com.tattvamedha.moms.telemedicine.service.TeleDashboardService;
import com.tattvamedha.moms.telemedicine.service.TeleNetworkService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

/** The organisation's telemedicine network (State hub to PHC / AAM) and its teleconsultation dashboard. */
@RestController
@RequestMapping("/api/v1/telemedicine")
@Tag(name = "Telemedicine network")
public class TeleNetworkController {

    private final TeleNetworkService network;
    private final TeleDashboardService dashboard;

    public TeleNetworkController(TeleNetworkService network, TeleDashboardService dashboard) {
        this.network = network;
        this.dashboard = dashboard;
    }

    @GetMapping("/network")
    @PreAuthorize("hasAnyAuthority('hospital.read', 'appointment.read', 'internal.service')")
    public ApiResponse<List<FacilityResponse>> list() {
        return ApiResponse.ok(network.list());
    }

    @PutMapping("/network/facilities/{hospitalId}")
    @Operation(summary = "Place a hospital in the network (level, hub it escalates to, HFR ID)")
    @PreAuthorize("hasAnyAuthority('tenant.configuration.manage', 'hospital.update')")
    public ApiResponse<FacilityResponse> save(@PathVariable UUID hospitalId, @Valid @RequestBody FacilityRequest r) {
        return ApiResponse.ok("TELE_FACILITY_SAVED", "Telemedicine network updated.", network.save(hospitalId, r));
    }

    @DeleteMapping("/network/facilities/{hospitalId}")
    @PreAuthorize("hasAnyAuthority('tenant.configuration.manage', 'hospital.update')")
    public ApiResponse<Void> remove(@PathVariable UUID hospitalId) {
        network.remove(hospitalId);
        return ApiResponse.ok("TELE_FACILITY_REMOVED", "Removed from the telemedicine network.", null);
    }

    @GetMapping("/dashboard")
    @Operation(summary = "Teleconsultations per facility over a period")
    @PreAuthorize("hasAnyAuthority('hospital.read', 'tenant.read')")
    public ApiResponse<DashboardResponse> dashboard(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ApiResponse.ok(dashboard.summary(from, to));
    }
}
