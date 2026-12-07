package com.tattvamedha.moms.administration.discovery;

import com.tattvamedha.moms.administration.security.JwtActorResolver;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DoctorPublicProfileController {

    private final DoctorPublicProfileService service;
    private final JwtActorResolver actors;

    public DoctorPublicProfileController(DoctorPublicProfileService service, JwtActorResolver actors) {
        this.service = service;
        this.actors = actors;
    }

    @GetMapping("/api/v1/administration/staff/{staffId}/public-profile")
    @PreAuthorize("hasAnyAuthority('administration.read','administration.view','administration.staff.read','staff.read','hospital.read')")
    public Map<String, Object> profile(@PathVariable UUID staffId, Authentication a) {
        return service.profile(actors.resolve(a), staffId);
    }

    @PutMapping("/api/v1/administration/staff/{staffId}/public-profile")
    @PreAuthorize("hasAnyAuthority('administration.staff.update','administration.manage','administration.staff.manage','staff.update','staff.manage','hospital.internal.manage')")
    public Map<String, Object> update(@PathVariable UUID staffId, @RequestBody DoctorPublicProfileService.ProfileRequest body, Authentication a) {
        return service.update(actors.resolve(a), staffId, body);
    }

    /** Service tokens only: published doctors working in the given hospitals. */
    @GetMapping("/api/v1/administration/internal/discovery/doctors")
    @PreAuthorize("hasAuthority('internal.service')")
    public List<Map<String, Object>> published(@RequestParam String hospitalIds, @RequestParam(required = false) UUID staffId) {
        List<UUID> ids = Arrays.stream(hospitalIds.split(",")).map(String::trim).filter(s -> !s.isEmpty()).limit(500).map(UUID::fromString).toList();
        return service.published(ids, staffId);
    }
}
