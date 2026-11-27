package com.tattvamedha.moms.department.controller;

import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.department.dto.response.DepartmentResponse;
import com.tattvamedha.moms.department.entity.Department;
import com.tattvamedha.moms.department.exception.ForbiddenOperationException;
import com.tattvamedha.moms.department.exception.ResourceNotFoundException;
import com.tattvamedha.moms.department.mapper.DepartmentMapper;
import com.tattvamedha.moms.department.repository.DepartmentRepository;
import com.tattvamedha.moms.department.security.CurrentActor;
import com.tattvamedha.moms.department.security.DepartmentAccessGuard;
import com.tattvamedha.moms.department.security.JwtActorResolver;
import com.tattvamedha.moms.department.service.DepartmentAuditService;
import java.util.Objects;
import java.util.UUID;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A department's picture (signage, reception, facility): stored in the central file store and linked here by id.
 * Only people who may update this department in its own hospital can change it.
 */
@RestController
@RequestMapping("/api/v1/departments/{id}/image")
public class DepartmentImageController {

    private final DepartmentRepository departments;
    private final DepartmentAccessGuard guard;
    private final DepartmentMapper mapper;
    private final DepartmentAuditService audit;
    private final FileReferenceClient files;
    private final JwtActorResolver actors;

    public DepartmentImageController(DepartmentRepository departments, DepartmentAccessGuard guard, DepartmentMapper mapper,
                                     DepartmentAuditService audit, FileReferenceClient files, JwtActorResolver actors) {
        this.departments = departments;
        this.guard = guard;
        this.mapper = mapper;
        this.audit = audit;
        this.files = files;
        this.actors = actors;
    }

    public record ImageRequest(UUID fileId) {
    }

    @PutMapping
    @PreAuthorize("hasAuthority('department.update')")
    @Transactional
    public DepartmentResponse set(@PathVariable UUID id, @RequestBody ImageRequest request, Authentication authentication) {
        return change(id, request.fileId(), actors.resolve(authentication));
    }

    @DeleteMapping
    @PreAuthorize("hasAuthority('department.update')")
    @Transactional
    public DepartmentResponse remove(@PathVariable UUID id, Authentication authentication) {
        return change(id, null, actors.resolve(authentication));
    }

    private DepartmentResponse change(UUID id, UUID fileId, CurrentActor actor) {
        Department department = departments.findByIdAndDeletedFalse(id).orElseThrow(() -> new ResourceNotFoundException("Department not found"));
        guard.requireRead(actor, department);
        if (!actor.primeSuperAdmin() && !actor.has("department.update")) {
            throw new ForbiddenOperationException("You cannot change this department's picture.");
        }
        UUID previous = department.getImageFileId();
        if (Objects.equals(previous, fileId)) {
            return mapper.department(department);
        }
        Scope scope = new Scope(department.getTenantId(), department.getHospitalId(), null);
        if (fileId != null) {
            files.attach(scope, fileId, "DEPARTMENT_IMAGE", id);
        }
        department.setImageFileId(fileId);
        department.setUpdatedBy(actor.userId());
        department = departments.save(department);
        if (previous != null) {
            files.retire(scope, previous, id);
        }
        audit.record(department, actor.userId(), fileId == null ? "DEPARTMENT_IMAGE_REMOVED" : "DEPARTMENT_IMAGE_UPDATED", "Department", id,
                fileId == null ? "Picture removed" : "Picture updated");
        return mapper.department(department);
    }
}
