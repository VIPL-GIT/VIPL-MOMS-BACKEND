package com.tattvamedha.moms.department.discovery;

import com.tattvamedha.moms.department.security.JwtActorResolver;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DepartmentPublicListingController {

    private final DepartmentPublicListingService service;
    private final JwtActorResolver actors;

    public DepartmentPublicListingController(DepartmentPublicListingService service, JwtActorResolver actors) {
        this.service = service;
        this.actors = actors;
    }

    @GetMapping("/api/v1/departments/public-listing")
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read')")
    public List<Map<String, Object>> listing(@RequestParam UUID hospitalId, Authentication a) {
        return service.listing(actors.resolve(a), hospitalId);
    }

    @PutMapping("/api/v1/departments/public-listing")
    @PreAuthorize("@permissionGuard.hasPermission(authentication,'department.update',#hospitalId)")
    public List<Map<String, Object>> update(@RequestParam UUID hospitalId, @RequestBody List<DepartmentPublicListingService.Item> items,
                                            Authentication a) {
        return service.update(actors.resolve(a), hospitalId, items);
    }

    /** Service tokens only: published departments of the given hospitals (public discovery API). */
    @GetMapping("/internal/discovery/departments")
    @PreAuthorize("hasAuthority('internal.service')")
    public List<Map<String, Object>> published(@RequestParam String hospitalIds) {
        List<UUID> ids = Arrays.stream(hospitalIds.split(",")).map(String::trim).filter(s -> !s.isEmpty()).limit(500).map(UUID::fromString).toList();
        return service.published(ids);
    }
}
