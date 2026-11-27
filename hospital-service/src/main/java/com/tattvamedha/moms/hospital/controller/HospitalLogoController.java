package com.tattvamedha.moms.hospital.controller;

import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.hospital.dto.response.HospitalResponse;
import com.tattvamedha.moms.hospital.entity.Hospital;
import com.tattvamedha.moms.hospital.exception.ForbiddenOperationException;
import com.tattvamedha.moms.hospital.exception.ResourceNotFoundException;
import com.tattvamedha.moms.hospital.mapper.HospitalMapper;
import com.tattvamedha.moms.hospital.repository.HospitalRepository;
import com.tattvamedha.moms.hospital.security.CurrentActor;
import com.tattvamedha.moms.hospital.security.HospitalAccessGuard;
import com.tattvamedha.moms.hospital.security.JwtActorResolver;
import com.tattvamedha.moms.hospital.service.HospitalAuditService;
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
 * A hospital's logo: the image lives in the central file store; the hospital keeps its id. Setting a new logo links
 * the uploaded file (checked to be a logo uploaded for this hospital) and retires the previous one.
 */
@RestController
@RequestMapping("/api/v1/hospitals/{id}/logo")
public class HospitalLogoController {

    private final HospitalRepository hospitals;
    private final HospitalAccessGuard guard;
    private final HospitalMapper mapper;
    private final HospitalAuditService audit;
    private final FileReferenceClient files;
    private final JwtActorResolver actors;

    public HospitalLogoController(HospitalRepository hospitals, HospitalAccessGuard guard, HospitalMapper mapper,
                                  HospitalAuditService audit, FileReferenceClient files, JwtActorResolver actors) {
        this.hospitals = hospitals;
        this.guard = guard;
        this.mapper = mapper;
        this.audit = audit;
        this.files = files;
        this.actors = actors;
    }

    public record LogoRequest(UUID fileId) {
    }

    @PutMapping
    @PreAuthorize("hasAnyAuthority('hospital.update', 'hospital.profile.manage')")
    @Transactional
    public HospitalResponse set(@PathVariable UUID id, @RequestBody LogoRequest request, Authentication authentication) {
        return change(id, request.fileId(), actors.resolve(authentication));
    }

    @DeleteMapping
    @PreAuthorize("hasAnyAuthority('hospital.update', 'hospital.profile.manage')")
    @Transactional
    public HospitalResponse remove(@PathVariable UUID id, Authentication authentication) {
        return change(id, null, actors.resolve(authentication));
    }

    private HospitalResponse change(UUID id, UUID fileId, CurrentActor actor) {
        Hospital hospital = hospitals.findByIdAndDeletedFalse(id).orElseThrow(() -> new ResourceNotFoundException("Hospital not found"));
        guard.requireHospitalRead(actor, hospital);
        if (!actor.primeSuperAdmin() && !actor.has("hospital.update") && !actor.has("hospital.profile.manage")) {
            throw new ForbiddenOperationException("You cannot change this hospital's logo.");
        }
        UUID previous = hospital.getLogoFileId();
        if (Objects.equals(previous, fileId)) {
            return mapper.hospital(hospital);
        }
        Scope scope = new Scope(hospital.getTenantId(), hospital.getId(), null);
        if (fileId != null) {
            files.attach(scope, fileId, "HOSPITAL_LOGO", id);
        }
        hospital.setLogoFileId(fileId);
        hospital.setUpdatedBy(actor.userId());
        hospital = hospitals.save(hospital);
        if (previous != null) {
            files.retire(scope, previous, id);
        }
        audit.record(hospital, actor.userId(), fileId == null ? "HOSPITAL_LOGO_REMOVED" : "HOSPITAL_LOGO_UPDATED", "Hospital", id,
                fileId == null ? "Logo removed" : "Logo updated");
        return mapper.hospital(hospital);
    }
}
