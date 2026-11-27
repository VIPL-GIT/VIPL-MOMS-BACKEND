package com.tattvamedha.moms.administration.controller;

import com.tattvamedha.moms.administration.dto.request.ModulePermissionRequest;
import com.tattvamedha.moms.administration.dto.request.ProvisionStaffAccessRequest;
import com.tattvamedha.moms.administration.dto.request.StaffAccessRequest;
import com.tattvamedha.moms.administration.dto.response.ModulePermissionResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessTemplateResponse;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import com.tattvamedha.moms.administration.security.JwtActorResolver;
import com.tattvamedha.moms.administration.service.StaffAccessService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/administration/staff")
public class StaffAccessController {

    private final StaffAccessService service;
    private final JwtActorResolver actors;

    public StaffAccessController(StaffAccessService service, JwtActorResolver actors) {
        this.service = service;
        this.actors = actors;
    }

    @GetMapping("/access-templates")
    @PreAuthorize("hasAnyAuthority('administration.read','administration.view','administration.staff.read','administration.access.manage','administration.manage','hospital.read','hospital.internal.manage','platform.admin')")
    public List<StaffAccessTemplateResponse> templates(Authentication authentication) {
        return service.templates(actors.resolve(authentication));
    }

    @GetMapping("/access-templates/{staffType}")
    @PreAuthorize("hasAnyAuthority('administration.read','administration.view','administration.staff.read','administration.access.manage','administration.manage','hospital.read','hospital.internal.manage','platform.admin')")
    public StaffAccessTemplateResponse template(@PathVariable StaffType staffType, Authentication authentication) {
        return service.template(staffType, actors.resolve(authentication));
    }

    @GetMapping("/{id}/access")
    @PreAuthorize("hasAnyAuthority('administration.read','administration.view','administration.staff.read','administration.access.manage','administration.manage','hospital.read','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse get(@PathVariable UUID id, Authentication authentication) {
        return service.get(id, actors.resolve(authentication));
    }

    @PutMapping("/{id}/access")
    @PreAuthorize("hasAnyAuthority('administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse save(@PathVariable UUID id, @Valid @RequestBody StaffAccessRequest request, Authentication authentication) {
        return service.save(id, request, actors.resolve(authentication));
    }


    @GetMapping("/{id}/access/modules")
    @PreAuthorize("hasAnyAuthority('administration.staff.access.read','administration.access.read','administration.read','administration.view','administration.staff.read','administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public List<ModulePermissionResponse> modules(@PathVariable UUID id, Authentication authentication) {
        return service.modulePermissions(id, actors.resolve(authentication));
    }

    @GetMapping("/{id}/access/modules/{moduleCode}")
    @PreAuthorize("hasAnyAuthority('administration.staff.access.read','administration.access.read','administration.read','administration.view','administration.staff.read','administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public ModulePermissionResponse module(
            @PathVariable UUID id,
            @PathVariable String moduleCode,
            Authentication authentication) {
        return service.modulePermission(id, moduleCode, actors.resolve(authentication));
    }

    @PostMapping("/{id}/access/modules")
    @PreAuthorize("hasAnyAuthority('administration.staff.access.create','administration.access.create','administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public ResponseEntity<StaffAccessResponse> createModule(
            @PathVariable UUID id,
            @Valid @RequestBody ModulePermissionRequest request,
            Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(service.createModulePermission(id, request, actors.resolve(authentication)));
    }

    @PutMapping("/{id}/access/modules/{moduleCode}")
    @PreAuthorize("hasAnyAuthority('administration.staff.access.update','administration.access.update','administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse updateModule(
            @PathVariable UUID id,
            @PathVariable String moduleCode,
            @Valid @RequestBody ModulePermissionRequest request,
            Authentication authentication) {
        return service.updateModulePermission(id, moduleCode, request, actors.resolve(authentication));
    }

    @DeleteMapping("/{id}/access/modules/{moduleCode}")
    @PreAuthorize("hasAnyAuthority('administration.staff.access.delete','administration.access.delete','administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse deleteModule(
            @PathVariable UUID id,
            @PathVariable String moduleCode,
            Authentication authentication) {
        return service.deleteModulePermission(id, moduleCode, actors.resolve(authentication));
    }

    @PostMapping("/{id}/access/apply-template")
    @PreAuthorize("hasAnyAuthority('administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse applyTemplate(@PathVariable UUID id, Authentication authentication) {
        return service.applyTemplate(id, actors.resolve(authentication));
    }

    @PostMapping("/{id}/access/provision")
    @PreAuthorize("hasAnyAuthority('administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse provision(@PathVariable UUID id, @RequestBody(required = false) ProvisionStaffAccessRequest request, Authentication authentication) {
        return service.provision(id, request == null ? new ProvisionStaffAccessRequest(true) : request, actors.resolve(authentication));
    }

    @PostMapping("/{id}/access/suspend")
    @PreAuthorize("hasAnyAuthority('administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse suspend(@PathVariable UUID id, Authentication authentication) {
        return service.suspend(id, actors.resolve(authentication));
    }

    @PostMapping("/{id}/access/revoke")
    @PreAuthorize("hasAnyAuthority('administration.access.manage','administration.staff.access.manage','administration.manage','hospital.internal.manage','platform.admin')")
    public StaffAccessResponse revoke(@PathVariable UUID id, Authentication authentication) {
        return service.revoke(id, actors.resolve(authentication));
    }
}
