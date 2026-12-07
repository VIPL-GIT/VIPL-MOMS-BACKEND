package com.tattvamedha.moms.hospital.discovery;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Service-token-only projections for the public discovery API and booking checks. Not routed by the gateway. */
@RestController
@RequestMapping("/api/v1/internal/discovery")
public class InternalDiscoveryController {

    private final PublicDiscoveryService service;

    public InternalDiscoveryController(PublicDiscoveryService service) {
        this.service = service;
    }

    @GetMapping("/facilities")
    @PreAuthorize("hasAuthority('internal.service')")
    public List<Map<String, Object>> facilities() {
        return service.publishedFacilities();
    }

    @GetMapping("/facilities/{hospitalId}/booking")
    @PreAuthorize("hasAuthority('internal.service')")
    public Map<String, Object> booking(@PathVariable UUID hospitalId) {
        return service.effective(hospitalId);
    }
}
