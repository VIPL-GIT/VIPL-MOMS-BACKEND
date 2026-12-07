package com.tattvamedha.moms.hospital.discovery;

import com.tattvamedha.moms.hospital.security.JwtActorResolver;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** Staff administration of public listing and online booking ("Public Profile & Online Booking"). */
@RestController
public class PublicProfileController {

    private final PublicDiscoveryService service;
    private final JwtActorResolver actors;

    public PublicProfileController(PublicDiscoveryService service, JwtActorResolver actors) {
        this.service = service;
        this.actors = actors;
    }

    @GetMapping("/api/v1/hospitals/public-settings/organisation")
    @PreAuthorize("hasAuthority('hospital.read') or hasAuthority('tenant.configuration.manage')")
    public PublicDiscoveryService.OrganisationSettings organisation(Authentication a) {
        var actor = actors.resolve(a);
        if (actor.organizationId() == null) return new PublicDiscoveryService.OrganisationSettings(false, false, false);
        return service.organisation(actor.organizationId());
    }

    @PutMapping("/api/v1/hospitals/public-settings/organisation")
    @PreAuthorize("hasAuthority('tenant.configuration.manage')")
    public PublicDiscoveryService.OrganisationSettings updateOrganisation(@RequestBody PublicDiscoveryService.OrganisationSettings body, Authentication a) {
        return service.updateOrganisation(actors.resolve(a), body);
    }

    @GetMapping("/api/v1/hospitals/{hospitalId}/public-profile")
    @PreAuthorize("hasAuthority('hospital.read')")
    public Map<String, Object> profile(@PathVariable UUID hospitalId, Authentication a) {
        return service.profile(actors.resolve(a), hospitalId);
    }

    @PutMapping("/api/v1/hospitals/{hospitalId}/public-profile")
    @PreAuthorize("@permissionGuard.hasPermission(authentication,'hospital.profile.manage',#hospitalId)")
    public Map<String, Object> update(@PathVariable UUID hospitalId, @RequestBody PublicDiscoveryService.ProfileRequest body, Authentication a) {
        return service.updateProfile(actors.resolve(a), hospitalId, body);
    }
}
