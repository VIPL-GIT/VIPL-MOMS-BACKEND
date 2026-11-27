package com.tattvamedha.moms.department.controller;

import com.tattvamedha.moms.department.repository.DepartmentLocationMappingRepository;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service lookup used before hospital-service permanently deletes a service location.
 * Only service tokens ({@code internal.service}) may call it.
 */
@RestController
public class InternalReferenceController {

    private static final Logger log = LoggerFactory.getLogger(InternalReferenceController.class);

    private final DepartmentLocationMappingRepository mappings;
    private final com.tattvamedha.moms.department.repository.DepartmentServiceMappingRepository serviceMappings;
    private final com.tattvamedha.moms.department.repository.DepartmentRepository departments;

    public InternalReferenceController(DepartmentLocationMappingRepository mappings,
                                       com.tattvamedha.moms.department.repository.DepartmentServiceMappingRepository serviceMappings,
                                       com.tattvamedha.moms.department.repository.DepartmentRepository departments) {
        this.mappings = mappings;
        this.serviceMappings = serviceMappings;
        this.departments = departments;
    }

    /**
     * Stable reference lookup for services that store a department ID: who owns it and whether it is ACTIVE.
     * Holders call this before writing a new reference, so an inactive, deleted or other-hospital department
     * can never be newly referenced (the guarantee the deletion quiet period relies on).
     */
    @GetMapping("/internal/departments/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public org.springframework.http.ResponseEntity<Map<String, Object>> department(@PathVariable UUID id) {
        return departments.findById(id)
                .filter(d -> !d.isDeleted())
                .map(d -> {
                    Map<String, Object> body = new java.util.LinkedHashMap<>();
                    body.put("departmentId", d.getId());
                    body.put("tenantId", d.getTenantId());
                    body.put("hospitalId", d.getHospitalId());
                    body.put("code", d.getDepartmentCode());
                    body.put("name", d.getDepartmentName());
                    body.put("status", d.getStatus().name());
                    return org.springframework.http.ResponseEntity.ok(body);
                })
                .orElseGet(() -> org.springframework.http.ResponseEntity.notFound().build());
    }

    /** Same contract as the platform services' {@code /internal/references/{type}/{id}}. */
    @GetMapping("/internal/references/{type}/{id}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public org.springframework.http.ResponseEntity<Map<String, Object>> references(@PathVariable String type, @PathVariable UUID id) {
        long count = switch (type) {
            case "healthcare-service" -> serviceMappings.countByHealthcareServiceId(id);
            case "service-location" -> mappings.countByServiceLocationId(id);
            default -> -1;
        };
        if (count < 0) {
            return org.springframework.http.ResponseEntity.notFound().build();
        }
        log.debug("Reference check type={} id={} references={}", type, id, count);
        return org.springframework.http.ResponseEntity.ok(Map.of("type", type, "id", id, "references", count));
    }

    @GetMapping("/api/v1/departments/internal/references/service-locations/{serviceLocationId}")
    @PreAuthorize("hasAuthority('internal.service')")
    @Transactional(readOnly = true)
    public Map<String, Object> serviceLocationReferences(@PathVariable UUID serviceLocationId) {
        long count = mappings.countByServiceLocationId(serviceLocationId);
        log.debug("Service location reference check id={} references={}", serviceLocationId, count);
        return Map.of("serviceLocationId", serviceLocationId, "references", count);
    }
}
