package com.tattvamedha.moms.admission.controller;

import com.tattvamedha.moms.admission.repository.WardBedRepository;
import com.tattvamedha.moms.common.api.ApiResponse;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.common.security.ScopeResolver;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service lookups used before hospital-service permanently deletes a physical bed.
 * Only service tokens ({@code internal.service}) may call it; scope comes from the X-Tenant-Id / X-Hospital-Id headers.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/admissions/internal/references")
@RequiredArgsConstructor
public class BedReferenceController {

    private final WardBedRepository wardBeds;
    private final ScopeResolver scopes;

    @GetMapping("/beds/{bedId}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public ApiResponse<Map<String, Object>> bedReferences(@PathVariable UUID bedId) {
        Scope scope = scopes.hospitalScope();
        long count = wardBeds.countByTenantIdAndHospitalIdAndBedId(scope.tenantId(), scope.hospitalId(), bedId);
        log.debug("Bed reference check bedId={} hospitalId={} references={}", bedId, scope.hospitalId(), count);
        return ApiResponse.ok(Map.of("bedId", bedId, "references", count));
    }
}
