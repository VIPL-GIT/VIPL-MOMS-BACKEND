package com.tattvamedha.moms.reporting.overview;

import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.reporting.overview.DashboardModels.Overview;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * One request for the whole first screen of the dashboard (web portal and MOMS Staff app).
 *
 * <ul>
 *   <li>200 with every widget the person may see; sources that did not answer are flagged in the widget
 *       ({@code UNAVAILABLE} or {@code STALE}) and {@code partial=true}, never replaced by zeros.</li>
 *   <li>403 for a hospital the person is not assigned to, or a workspace their permissions do not open.</li>
 *   <li>422 for an unknown workspace, a malformed hospital or a date outside the last year.</li>
 * </ul>
 * The answer is personal and is never cached by browsers or proxies.
 */
@RestController
@RequestMapping("/api/v1/dashboard")
@Tag(name = "Dashboards")
@RequiredArgsConstructor
public class DashboardOverviewController {

    private final DashboardOverviewService overview;

    @GetMapping("/overview")
    @Operation(summary = "Role-based dashboard: widgets, worklist previews and shortcuts for the signed-in person")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<ApiResponse<Overview>> overview(
            @RequestParam(required = false) String workspace,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            HttpServletRequest request) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore().cachePrivate())
                .body(ApiResponse.ok(overview.overview(workspace, date, request)));
    }
}
