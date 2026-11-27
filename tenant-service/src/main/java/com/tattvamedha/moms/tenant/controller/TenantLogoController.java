package com.tattvamedha.moms.tenant.controller;

import com.tattvamedha.moms.common.files.FileReferenceClient;
import com.tattvamedha.moms.common.security.Scope;
import com.tattvamedha.moms.tenant.dto.response.TenantResponse;
import com.tattvamedha.moms.tenant.entity.Tenant;
import com.tattvamedha.moms.tenant.exception.ResourceNotFoundException;
import com.tattvamedha.moms.tenant.mapper.TenantMapper;
import com.tattvamedha.moms.tenant.repository.TenantRepository;
import com.tattvamedha.moms.tenant.security.CurrentActor;
import com.tattvamedha.moms.tenant.security.JwtActorResolver;
import com.tattvamedha.moms.tenant.security.TenantAccessGuard;
import com.tattvamedha.moms.tenant.service.TenantAuditService;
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
 * The organisation's logo: the image lives in the central file store; the tenant keeps its id. Only the
 * organisation's own administrators (or the platform) change it; a logo uploaded for another organisation is refused.
 */
@RestController
@RequestMapping("/api/v1/tenants/{id}/logo")
public class TenantLogoController {

    private final TenantRepository tenants;
    private final TenantAccessGuard guard;
    private final TenantMapper mapper;
    private final TenantAuditService audit;
    private final FileReferenceClient files;
    private final JwtActorResolver actors;

    public TenantLogoController(TenantRepository tenants, TenantAccessGuard guard, TenantMapper mapper, TenantAuditService audit,
                                FileReferenceClient files, JwtActorResolver actors) {
        this.tenants = tenants;
        this.guard = guard;
        this.mapper = mapper;
        this.audit = audit;
        this.files = files;
        this.actors = actors;
    }

    public record LogoRequest(UUID fileId) {
    }

    @PutMapping
    @PreAuthorize("hasAuthority('tenant.update')")
    @Transactional
    public TenantResponse set(@PathVariable UUID id, @RequestBody LogoRequest request, Authentication authentication) {
        return change(id, request.fileId(), actors.resolve(authentication));
    }

    @DeleteMapping
    @PreAuthorize("hasAuthority('tenant.update')")
    @Transactional
    public TenantResponse remove(@PathVariable UUID id, Authentication authentication) {
        return change(id, null, actors.resolve(authentication));
    }

    private TenantResponse change(UUID id, UUID fileId, CurrentActor actor) {
        guard.requireTenantScope(actor, id);
        Tenant tenant = tenants.findById(id).orElseThrow(() -> new ResourceNotFoundException("Organisation not found"));
        UUID previous = tenant.getLogoFileId();
        if (Objects.equals(previous, fileId)) {
            return mapper.tenant(tenant);
        }
        Scope scope = new Scope(tenant.getId(), null, null);
        if (fileId != null) {
            files.attach(scope, fileId, "TENANT_LOGO", id);
        }
        tenant.setLogoFileId(fileId);
        tenant.setUpdatedBy(actor.userId());
        tenant = tenants.save(tenant);
        if (previous != null) {
            files.retire(scope, previous, id);
        }
        audit.record(id, actor.userId(), fileId == null ? "TENANT_LOGO_REMOVED" : "TENANT_LOGO_UPDATED", "Tenant", id,
                fileId == null ? "Logo removed" : "Logo updated");
        return mapper.tenant(tenant);
    }
}
