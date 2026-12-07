package com.tattvamedha.moms.department.controller;

import com.tattvamedha.moms.department.dto.request.*;
import com.tattvamedha.moms.department.dto.response.*;
import com.tattvamedha.moms.department.entity.enums.DepartmentStatus;
import com.tattvamedha.moms.department.entity.enums.DepartmentType;
import com.tattvamedha.moms.department.security.JwtActorResolver;
import com.tattvamedha.moms.department.service.DepartmentService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/departments")
public class DepartmentController {
    private final DepartmentService service;
    private final JwtActorResolver actors;
    private final com.tattvamedha.moms.department.service.DepartmentDeletionService deletion;

    public DepartmentController(DepartmentService service, JwtActorResolver actors,
                                com.tattvamedha.moms.department.service.DepartmentDeletionService deletion) {
        this.deletion = deletion;
        this.service = service;
        this.actors = actors;
    }

    @PostMapping
    @PreAuthorize("hasAuthority('department.create')")
    public ResponseEntity<DepartmentResponse> create(@Valid @RequestBody CreateDepartmentRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(request, actors.resolve(authentication)));
    }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read','platform.admin')")
    public com.tattvamedha.moms.common.api.PageResponse<DepartmentResponse> list(
            @RequestParam(required = false) UUID tenantId,
            @RequestParam(required = false) UUID hospitalId,
            @RequestParam(required = false) UUID parentDepartmentId,
            @RequestParam(required = false) DepartmentType type,
            @RequestParam(required = false) DepartmentStatus status,
            @RequestParam(required = false) String search,
            @PageableDefault(size = 20, sort = "departmentName") Pageable pageable,
            Authentication authentication) {
        return com.tattvamedha.moms.common.api.PageResponse.of(service.list(tenantId, hospitalId, parentDepartmentId, type, status, search, pageable, actors.resolve(authentication)), v -> v);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read','platform.admin')")
    public DepartmentResponse get(@PathVariable UUID id, Authentication authentication) {
        return service.get(id, actors.resolve(authentication));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('department.update')")
    public DepartmentResponse update(@PathVariable UUID id, @Valid @RequestBody UpdateDepartmentRequest request, Authentication authentication) {
        return service.update(id, request, actors.resolve(authentication));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('department.status.update')")
    public DepartmentResponse status(@PathVariable UUID id, @Valid @RequestBody ChangeDepartmentStatusRequest request, Authentication authentication) {
        return service.changeStatus(id, request, actors.resolve(authentication));
    }

    @GetMapping("/{id}/head-assignments")
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read','platform.admin')")
    public List<DepartmentHeadAssignmentResponse> headAssignments(@PathVariable UUID id, Authentication authentication) {
        return service.headAssignments(id, actors.resolve(authentication));
    }

    @PutMapping("/{id}/head")
    @PreAuthorize("hasAuthority('department.head.assign')")
    public DepartmentHeadAssignmentResponse assignHead(@PathVariable UUID id, @Valid @RequestBody AssignDepartmentHeadRequest request, Authentication authentication) {
        return service.assignHead(id, request, actors.resolve(authentication));
    }

    @DeleteMapping("/{id}/head")
    @PreAuthorize("hasAuthority('department.head.assign')")
    public ResponseEntity<Void> clearHead(@PathVariable UUID id, Authentication authentication) {
        service.clearHead(id, actors.resolve(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/specialties")
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read','platform.admin')")
    public List<DepartmentSpecialtyResponse> specialties(@PathVariable UUID id, Authentication authentication) {
        return service.specialties(id, actors.resolve(authentication));
    }

    @PostMapping("/{id}/specialties")
    @PreAuthorize("hasAuthority('department.update')")
    public ResponseEntity<DepartmentSpecialtyResponse> addSpecialty(@PathVariable UUID id, @Valid @RequestBody DepartmentSpecialtyRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addSpecialty(id, request, actors.resolve(authentication)));
    }

    @DeleteMapping("/{id}/specialties/{specialtyId}")
    @PreAuthorize("hasAuthority('department.update')")
    public ResponseEntity<Void> removeSpecialty(@PathVariable UUID id, @PathVariable UUID specialtyId, Authentication authentication) {
        service.removeSpecialty(id, specialtyId, actors.resolve(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/service-mappings")
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read','platform.admin')")
    public List<DepartmentServiceMappingResponse> serviceMappings(@PathVariable UUID id, Authentication authentication) {
        return service.serviceMappings(id, actors.resolve(authentication));
    }

    @PostMapping("/{id}/service-mappings")
    @PreAuthorize("hasAuthority('department.update')")
    public ResponseEntity<DepartmentServiceMappingResponse> addServiceMapping(@PathVariable UUID id, @Valid @RequestBody DepartmentServiceMappingRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addServiceMapping(id, request, actors.resolve(authentication)));
    }

    @DeleteMapping("/{id}/service-mappings/{mappingId}")
    @PreAuthorize("hasAuthority('department.update')")
    public ResponseEntity<Void> removeServiceMapping(@PathVariable UUID id, @PathVariable UUID mappingId, Authentication authentication) {
        service.removeServiceMapping(id, mappingId, actors.resolve(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/locations")
    @PreAuthorize("hasAnyAuthority('department.read','department.view','hospital.read','platform.admin')")
    public List<DepartmentLocationMappingResponse> locations(@PathVariable UUID id, Authentication authentication) {
        return service.locationMappings(id, actors.resolve(authentication));
    }

    @PostMapping("/{id}/locations")
    @PreAuthorize("hasAuthority('department.update')")
    public ResponseEntity<DepartmentLocationMappingResponse> addLocation(@PathVariable UUID id, @Valid @RequestBody DepartmentLocationMappingRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.addLocationMapping(id, request, actors.resolve(authentication)));
    }

    @DeleteMapping("/{id}/locations/{mappingId}")
    @PreAuthorize("hasAuthority('department.update')")
    public ResponseEntity<Void> removeLocation(@PathVariable UUID id, @PathVariable UUID mappingId, Authentication authentication) {
        service.removeLocationMapping(id, mappingId, actors.resolve(authentication));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/status-history")
    @PreAuthorize("hasAnyAuthority('department.history.read','department.read','hospital.read','platform.admin')")
    public com.tattvamedha.moms.common.api.PageResponse<DepartmentStatusHistoryResponse> history(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,Authentication authentication) {
        return service.history(id,page,size, actors.resolve(authentication));
    }

    @GetMapping("/{id}/audit-history")
    @PreAuthorize("hasAnyAuthority('department.audit.read','department.read','hospital.read','platform.admin')")
    public com.tattvamedha.moms.common.api.PageResponse<DepartmentAuditResponse> audit(@PathVariable UUID id,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,Authentication authentication) {
        return service.audit(id,page,size, actors.resolve(authentication));
    }

    /** Permanently deletes a DRAFT/INACTIVE department that nothing uses. To retire a used department, archive it instead. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('department.delete')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, Authentication authentication) {
        deletion.delete(id, actors.resolve(authentication));
        return ResponseEntity.noContent().build();
    }
}
