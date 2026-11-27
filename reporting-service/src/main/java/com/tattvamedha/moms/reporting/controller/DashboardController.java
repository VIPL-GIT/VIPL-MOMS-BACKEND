package com.tattvamedha.moms.reporting.controller;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.reporting.service.DashboardService;
import com.tattvamedha.moms.reporting.service.DashboardService.Dashboard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/reports")
@Tag(name = "Dashboards")
@RequiredArgsConstructor
public class DashboardController {

    private final DashboardService dashboards;

    @GetMapping("/dashboard")
    @Operation(summary = "Hospital operations dashboard for a day (live figures; unavailable sections flagged)")
    @PreAuthorize("hasAuthority('reports.dashboard.read')")
    public ApiResponse<Dashboard> dashboard(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResponse.ok(dashboards.dashboard(date));
    }
}
