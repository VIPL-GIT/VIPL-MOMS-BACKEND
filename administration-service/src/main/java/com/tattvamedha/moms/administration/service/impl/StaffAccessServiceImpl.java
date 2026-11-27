package com.tattvamedha.moms.administration.service.impl;

import com.tattvamedha.moms.administration.dto.request.ModulePermissionRequest;
import com.tattvamedha.moms.administration.dto.request.ProvisionStaffAccessRequest;
import com.tattvamedha.moms.administration.dto.request.StaffAccessRequest;
import com.tattvamedha.moms.administration.dto.response.ModulePermissionResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessResponse;
import com.tattvamedha.moms.administration.dto.response.StaffAccessTemplateResponse;
import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.entity.StaffAccessRole;
import com.tattvamedha.moms.administration.entity.StaffApplicationAccess;
import com.tattvamedha.moms.administration.entity.StaffModulePermission;
import com.tattvamedha.moms.administration.entity.enums.InvitationChannel;
import com.tattvamedha.moms.administration.entity.enums.PortalAccessStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import com.tattvamedha.moms.administration.exception.ForbiddenOperationException;
import com.tattvamedha.moms.administration.exception.InvalidRequestException;
import com.tattvamedha.moms.administration.exception.ResourceNotFoundException;
import com.tattvamedha.moms.administration.integration.auth.AuthProvisioningClient;
import com.tattvamedha.moms.administration.integration.auth.AuthStaffProvisioningRequest;
import com.tattvamedha.moms.administration.integration.auth.AuthStaffProvisioningResponse;
import com.tattvamedha.moms.administration.repository.StaffAccessRoleRepository;
import com.tattvamedha.moms.administration.repository.StaffApplicationAccessRepository;
import com.tattvamedha.moms.administration.repository.StaffModulePermissionRepository;
import com.tattvamedha.moms.administration.repository.StaffRepository;
import com.tattvamedha.moms.administration.security.CurrentActor;
import com.tattvamedha.moms.administration.security.StaffAccessGuard;
import com.tattvamedha.moms.administration.service.StaffAccessService;
import com.tattvamedha.moms.administration.service.StaffAccessTemplateCatalog;
import com.tattvamedha.moms.administration.service.StaffAuditService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StaffAccessServiceImpl implements StaffAccessService {

    private static final Logger log = LoggerFactory.getLogger(StaffAccessServiceImpl.class);

    private final StaffRepository staffRepository;
    private final StaffApplicationAccessRepository accessRepository;
    private final StaffAccessRoleRepository roleRepository;
    private final StaffModulePermissionRepository permissionRepository;
    private final StaffAccessTemplateCatalog templates;
    private final StaffAccessGuard guard;
    private final StaffAuditService auditService;
    private final AuthProvisioningClient authClient;

    public StaffAccessServiceImpl(
            StaffRepository staffRepository,
            StaffApplicationAccessRepository accessRepository,
            StaffAccessRoleRepository roleRepository,
            StaffModulePermissionRepository permissionRepository,
            StaffAccessTemplateCatalog templates,
            StaffAccessGuard guard,
            StaffAuditService auditService,
            AuthProvisioningClient authClient
    ) {
        this.staffRepository = staffRepository;
        this.accessRepository = accessRepository;
        this.roleRepository = roleRepository;
        this.permissionRepository = permissionRepository;
        this.templates = templates;
        this.guard = guard;
        this.auditService = auditService;
        this.authClient = authClient;
    }

    @Override
    @Transactional(readOnly = true)
    public StaffAccessResponse get(UUID staffId, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        guard.requireRead(actor, staff);
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId).orElse(null);
        return response(staff, access);
    }

    @Override
    @Transactional
    public StaffAccessResponse save(UUID staffId, StaffAccessRequest request, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessManage(actor, staff);
        validateAccessRequest(staff, request);

        StaffApplicationAccess access = accessRepository.findByStaffId(staffId).orElseGet(StaffApplicationAccess::new);
        boolean created = access.getId() == null;
        access.setStaffId(staffId);
        access.setWebAccessEnabled(request.webAccessEnabled());
        access.setMobileAccessEnabled(request.mobileAccessEnabled());
        access.setInvitationChannel(request.invitationChannel());

        boolean disablingAllChannels = !request.webAccessEnabled() && !request.mobileAccessEnabled();
        if (disablingAllChannels) {
            access.setAccessStatus(access.getAuthUserId() == null ? PortalAccessStatus.NOT_PROVISIONED : PortalAccessStatus.REVOKED);
        } else {
            // Any policy/channel change requires the effective Auth account claims
            // to be re-synchronized before the new permissions are trusted.
            access.setAccessStatus(access.getAuthUserId() == null
                    ? PortalAccessStatus.CONFIGURED
                    : PortalAccessStatus.PENDING_PROVISIONING);
        }

        access.setLastProvisioningError(null);
        access.setLastAccessSyncAt(Instant.now());
        if (created) access.setCreatedBy(actor.userId()); else access.setUpdatedBy(actor.userId());
        access = accessRepository.save(access);

        replaceRoles(staffId, request.roleCodes(), actor.userId());
        replacePermissions(staffId, request.modulePermissions(), actor.userId());

        if (disablingAllChannels && access.getAuthUserId() != null) {
            if (authClient.enabled()) {
                try {
                    authClient.revoke(staffId, access.getAuthUserId());
                    access.setLastAccessSyncAt(Instant.now());
                } catch (RuntimeException ex) {
                    access.setLastProvisioningError("Local access is revoked, but Auth Service revoke sync failed: " + safeError(ex));
                }
            } else {
                access.setLastProvisioningError("Local access is revoked. Auth Service integration is disabled, so remote account revocation must be completed before relying on this state.");
            }
            access.setUpdatedBy(actor.userId());
            access = accessRepository.save(access);
        }

        auditService.record(staff, actor.userId(), "STAFF_ACCESS_CONFIGURED", "StaffApplicationAccess", access.getId(),
                "Web=" + request.webAccessEnabled() + ", mobile=" + request.mobileAccessEnabled() + ", roles=" + normalizedRoles(request.roleCodes()));
        return response(staff, access);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ModulePermissionResponse> modulePermissions(UUID staffId, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessRead(actor, staff);
        return permissionRepository.findAllByStaffIdOrderByModuleCodeAsc(staffId).stream()
                .map(this::moduleResponse)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public ModulePermissionResponse modulePermission(UUID staffId, String moduleCode, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessRead(actor, staff);
        String normalized = requiredSupportedModule(moduleCode);
        return permissionRepository.findByStaffIdAndModuleCode(staffId, normalized)
                .map(this::moduleResponse)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Module access is not configured for " + normalized));
    }

    @Override
    @Transactional
    public StaffAccessResponse createModulePermission(
            UUID staffId, ModulePermissionRequest request, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessCreate(actor, staff);
        String moduleCode = requiredSupportedModule(request.moduleCode());
        validateModulePermission(moduleCode, request);
        if (permissionRepository.existsByStaffIdAndModuleCode(staffId, moduleCode)) {
            throw new com.tattvamedha.moms.administration.exception.ConflictException(
                    "Module access already exists for " + moduleCode);
        }
        StaffModulePermission entity = toPermissionEntity(staffId, moduleCode, request, actor.userId());
        permissionRepository.saveAndFlush(entity);
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId).orElse(null);
        synchronizeAuthoritiesAfterModuleMutation(staff, access, actor.userId());
        auditService.record(staff, actor.userId(), "STAFF_MODULE_ACCESS_CREATED",
                "StaffModulePermission", entity.getId(), moduleAuditDetail(entity));
        return response(staff, access);
    }

    @Override
    @Transactional
    public StaffAccessResponse updateModulePermission(
            UUID staffId, String moduleCode, ModulePermissionRequest request, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessUpdate(actor, staff);
        String normalized = requiredSupportedModule(moduleCode);
        if (request.moduleCode() != null && !request.moduleCode().isBlank()
                && !normalized.equals(templates.normalizeModule(request.moduleCode()))) {
            throw new InvalidRequestException("Request moduleCode must match path moduleCode");
        }
        validateModulePermission(normalized, request);
        StaffModulePermission entity = permissionRepository.findByStaffIdAndModuleCode(staffId, normalized)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Module access is not configured for " + normalized));
        applyPermission(entity, request);
        entity.setUpdatedBy(actor.userId());
        entity = permissionRepository.saveAndFlush(entity);
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId).orElse(null);
        synchronizeAuthoritiesAfterModuleMutation(staff, access, actor.userId());
        auditService.record(staff, actor.userId(), "STAFF_MODULE_ACCESS_UPDATED",
                "StaffModulePermission", entity.getId(), moduleAuditDetail(entity));
        return response(staff, access);
    }

    @Override
    @Transactional
    public StaffAccessResponse deleteModulePermission(
            UUID staffId, String moduleCode, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessDelete(actor, staff);
        String normalized = requiredSupportedModule(moduleCode);
        StaffModulePermission entity = permissionRepository.findByStaffIdAndModuleCode(staffId, normalized)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Module access is not configured for " + normalized));
        UUID entityId = entity.getId();
        String detail = moduleAuditDetail(entity);
        permissionRepository.delete(entity);
        permissionRepository.flush();
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId).orElse(null);
        synchronizeAuthoritiesAfterModuleMutation(staff, access, actor.userId());
        auditService.record(staff, actor.userId(), "STAFF_MODULE_ACCESS_DELETED",
                "StaffModulePermission", entityId, detail);
        return response(staff, access);
    }

    @Override
    @Transactional
    public StaffAccessResponse applyTemplate(UUID staffId, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessManage(actor, staff);
        StaffAccessTemplateResponse template = templates.template(staff.getStaffType());

        List<ModulePermissionRequest> permissions = template.modulePermissions().stream()
                .map(p -> new ModulePermissionRequest(
                        p.moduleCode(), p.canRead(), p.canCreate(), p.canUpdate(), p.canDelete(), p.canApprove(), p.canExport()
                ))
                .toList();

        StaffAccessRequest request = new StaffAccessRequest(
                template.webAccessRecommended(),
                template.mobileAccessRecommended(),
                invitationChannel(staff),
                Set.of(template.recommendedRoleCode()),
                permissions
        );
        return save(staffId, request, actor);
    }

    @Override
    @Transactional
    public StaffAccessResponse provision(UUID staffId, ProvisionStaffAccessRequest request, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessManage(actor, staff);

        StaffApplicationAccess access = accessRepository.findByStaffId(staffId)
                .orElseThrow(() -> new InvalidRequestException("Configure web/mobile access before provisioning an Auth account"));

        if (!access.isWebAccessEnabled() && !access.isMobileAccessEnabled()) {
            throw new InvalidRequestException("Enable web or mobile access before provisioning");
        }
        if (staff.getStatus() == StaffStatus.SUSPENDED || staff.getStatus() == StaffStatus.TERMINATED
                || staff.getStatus() == StaffStatus.RETIRED || staff.getStatus() == StaffStatus.ARCHIVED) {
            throw new InvalidRequestException("Portal and mobile access cannot be given to staff who are " + staff.getStatus().name().toLowerCase().replace('_', ' ') + ".");
        }
        if (isBlank(staff.getWorkEmail()) && isBlank(staff.getMobile())) {
            throw new InvalidRequestException("Add a work email or mobile number to this staff member before creating a sign-in account. "
                    + "The sign-in account uses it for invitations and password recovery.");
        }
        if (!authClient.enabled()) {
            access.setAccessStatus(PortalAccessStatus.PENDING_PROVISIONING);
            access.setLastProvisioningError("Auth Service staff provisioning integration is disabled by configuration. Set AUTH_STAFF_PROVISIONING_ENABLED=true and configure the matching internal service token.");
            access.setUpdatedBy(actor.userId());
            access = accessRepository.save(access);
            auditService.record(staff, actor.userId(), "STAFF_ACCESS_PROVISIONING_PENDING", "StaffApplicationAccess", access.getId(),
                    "Access configuration is ready; Auth Service provisioning integration is disabled");
            return response(staff, access);
        }

        access.setAccessStatus(PortalAccessStatus.PENDING_PROVISIONING);
        access.setLastProvisioningError(null);
        access.setUpdatedBy(actor.userId());
        accessRepository.save(access);

        try {
            List<String> roles = roles(staffId);
            List<String> authorities = authorities(staffId);
            AuthStaffProvisioningRequest payload = new AuthStaffProvisioningRequest(
                    staff.getId(),
                    staff.getPersonId(),
                    staff.getTenantId(),
                    staff.getPrimaryHospitalId(),
                    staff.getPrimaryDepartmentId(),
                    staff.getEmployeeCode(),
                    staff.getDisplayName(),
                    staff.getWorkEmail(),
                    staff.getMobile(),
                    access.isWebAccessEnabled(),
                    access.isMobileAccessEnabled(),
                    roles,
                    authorities,
                    request != null && request.sendInvitation(),
                    access.getInvitationChannel().name()
            );

            AuthStaffProvisioningResponse provisioned = authClient.provision(payload);
            if (provisioned != null) {
                access.setAuthUserId(provisioned.authUserId());
                access.setInvitationDestinationMasked(provisioned.destinationMasked());
                access.setAccessStatus(resolveRemoteStatus(provisioned.status(), request != null && request.sendInvitation()));
            } else {
                access.setAccessStatus(request != null && request.sendInvitation()
                        ? PortalAccessStatus.INVITATION_PENDING
                        : PortalAccessStatus.PENDING_ACTIVATION);
            }
            access.setLastProvisionedAt(Instant.now());
            access.setLastAccessSyncAt(Instant.now());
            access.setLastProvisioningError(null);
            access.setUpdatedBy(actor.userId());
            access = accessRepository.save(access);
            auditService.record(staff, actor.userId(), "STAFF_ACCESS_PROVISIONED", "StaffApplicationAccess", access.getId(),
                    "Auth account provisioning requested");
            log.info("Staff Auth provisioning completed staffId={} authUserId={} status={}", staffId, access.getAuthUserId(), access.getAccessStatus());
            return response(staff, access);
        } catch (RuntimeException ex) {
            access.setAccessStatus(PortalAccessStatus.PROVISIONING_FAILED);
            access.setLastAccessSyncAt(Instant.now());
            access.setLastProvisioningError(safeError(ex));
            access.setUpdatedBy(actor.userId());
            accessRepository.save(access);
            auditService.record(staff, actor.userId(), "STAFF_ACCESS_PROVISIONING_FAILED", "StaffApplicationAccess", access.getId(),
                    "Auth account provisioning failed");
            log.warn("Staff Auth provisioning failed staffId={} errorType={}", staffId, ex.getClass().getSimpleName());
            return response(staff, access);
        }
    }

    @Override
    @Transactional
    public StaffAccessResponse suspend(UUID staffId, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessManage(actor, staff);
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId)
                .orElseThrow(() -> new InvalidRequestException("Staff access is not configured"));
        suspendInternal(staff, access, actor.userId(), true);
        return response(staff, access);
    }

    @Override
    @Transactional
    public StaffAccessResponse revoke(UUID staffId, CurrentActor actor) {
        Staff staff = requiredStaff(staffId);
        requireAccessManage(actor, staff);
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId)
                .orElseThrow(() -> new InvalidRequestException("Staff access is not configured"));
        revokeInternal(staff, access, actor.userId(), true);
        return response(staff, access);
    }

    @Override
    @Transactional(readOnly = true)
    public List<StaffAccessTemplateResponse> templates(CurrentActor actor) {
        requireTemplateRead(actor);
        return templates.allTemplates();
    }

    @Override
    @Transactional(readOnly = true)
    public StaffAccessTemplateResponse template(StaffType staffType, CurrentActor actor) {
        requireTemplateRead(actor);
        return templates.template(staffType);
    }

    @Override
    @Transactional
    public void handleEmploymentStatus(UUID staffId, StaffStatus status, UUID actorId) {
        Staff staff = staffRepository.findById(staffId).orElse(null);
        if (staff == null) return;
        StaffApplicationAccess access = accessRepository.findByStaffId(staffId).orElse(null);
        if (access == null) return;

        if (status == StaffStatus.SUSPENDED || status == StaffStatus.INACTIVE) {
            suspendInternal(staff, access, actorId, false);
        } else if (status == StaffStatus.TERMINATED || status == StaffStatus.RETIRED || status == StaffStatus.ARCHIVED) {
            revokeInternal(staff, access, actorId, false);
        }
    }

    private void suspendInternal(Staff staff, StaffApplicationAccess access, UUID actorId, boolean audit) {
        if (authClient.enabled() && access.getAuthUserId() != null) {
            try { authClient.suspend(staff.getId(), access.getAuthUserId()); }
            catch (RuntimeException ex) { access.setLastProvisioningError(safeError(ex)); }
        }
        access.setAccessStatus(PortalAccessStatus.SUSPENDED);
        access.setLastAccessSyncAt(Instant.now());
        access.setUpdatedBy(actorId);
        accessRepository.save(access);
        if (audit) auditService.record(staff, actorId, "STAFF_ACCESS_SUSPENDED", "StaffApplicationAccess", access.getId(), "Web/mobile login access suspended");
    }

    private void revokeInternal(Staff staff, StaffApplicationAccess access, UUID actorId, boolean audit) {
        if (authClient.enabled() && access.getAuthUserId() != null) {
            try { authClient.revoke(staff.getId(), access.getAuthUserId()); }
            catch (RuntimeException ex) { access.setLastProvisioningError(safeError(ex)); }
        }
        access.setAccessStatus(PortalAccessStatus.REVOKED);
        access.setWebAccessEnabled(false);
        access.setMobileAccessEnabled(false);
        access.setLastAccessSyncAt(Instant.now());
        access.setUpdatedBy(actorId);
        accessRepository.save(access);
        if (audit) auditService.record(staff, actorId, "STAFF_ACCESS_REVOKED", "StaffApplicationAccess", access.getId(), "Web/mobile login access revoked");
    }

    private StaffAccessResponse response(Staff staff, StaffApplicationAccess access) {
        List<String> roles = roles(staff.getId());
        List<ModulePermissionResponse> permissions = permissionRepository
                .findAllByStaffIdOrderByModuleCodeAsc(staff.getId()).stream()
                .map(this::moduleResponse)
                .toList();

        Set<String> effective = new LinkedHashSet<>();
        permissions.forEach(p -> effective.addAll(p.authorities()));

        if (access == null) {
            return new StaffAccessResponse(
                    staff.getId(), null, false, false, PortalAccessStatus.NOT_PROVISIONED,
                    InvitationChannel.NONE, null, roles, permissions, List.copyOf(effective),
                    null, null, null, authClient.enabled()
            );
        }

        return new StaffAccessResponse(
                staff.getId(),
                access.getAuthUserId(),
                access.isWebAccessEnabled(),
                access.isMobileAccessEnabled(),
                access.getAccessStatus(),
                access.getInvitationChannel(),
                access.getInvitationDestinationMasked(),
                roles,
                permissions,
                List.copyOf(effective),
                access.getLastProvisionedAt(),
                access.getLastAccessSyncAt(),
                access.getLastProvisioningError(),
                authClient.enabled()
        );
    }

    private void replaceRoles(UUID staffId, Set<String> roleCodes, UUID actorId) {
        roleRepository.deleteAllByStaffId(staffId);
        roleRepository.flush();
        List<String> normalized = normalizedRoles(roleCodes);
        boolean primary = true;
        for (String roleCode : normalized) {
            StaffAccessRole role = new StaffAccessRole();
            role.setStaffId(staffId);
            role.setRoleCode(roleCode);
            role.setPrimaryRole(primary);
            role.setCreatedBy(actorId);
            roleRepository.save(role);
            primary = false;
        }
    }

    private void replacePermissions(UUID staffId, List<ModulePermissionRequest> requested, UUID actorId) {
        permissionRepository.deleteAllByStaffId(staffId);
        permissionRepository.flush();
        Set<String> seen = new LinkedHashSet<>();
        for (ModulePermissionRequest p : requested) {
            String moduleCode = requiredSupportedModule(p.moduleCode());
            if (!seen.add(moduleCode)) throw new InvalidRequestException("A module was selected more than once. Remove the duplicate and try again.");
            validateModulePermission(moduleCode, p);
            permissionRepository.save(toPermissionEntity(staffId, moduleCode, p, actorId));
        }
    }

    private ModulePermissionResponse moduleResponse(StaffModulePermission permission) {
        return templates.permission(
                permission.getModuleCode(),
                permission.isCanRead(),
                permission.isCanCreate(),
                permission.isCanUpdate(),
                permission.isCanDelete(),
                permission.isCanApprove(),
                permission.isCanExport());
    }

    private String requiredSupportedModule(String moduleCode) {
        String normalized = templates.normalizeModule(moduleCode);
        if (normalized.isBlank() || !templates.supportedModule(normalized)) {
            throw new InvalidRequestException("One of the selected modules is not available. Refresh the page and try again.");
        }
        return normalized;
    }

    private void validateModulePermission(String moduleCode, ModulePermissionRequest permission) {
        if (!permission.canRead() && (permission.canCreate() || permission.canUpdate()
                || permission.canDelete() || permission.canApprove() || permission.canExport())) {
            throw new InvalidRequestException(
                    "Read permission is required when another action is enabled for module " + moduleCode);
        }
    }

    private StaffModulePermission toPermissionEntity(
            UUID staffId, String moduleCode, ModulePermissionRequest request, UUID actorId) {
        StaffModulePermission entity = new StaffModulePermission();
        entity.setStaffId(staffId);
        entity.setModuleCode(moduleCode);
        applyPermission(entity, request);
        entity.setCreatedBy(actorId);
        return entity;
    }

    private void applyPermission(StaffModulePermission entity, ModulePermissionRequest request) {
        entity.setCanRead(request.canRead());
        entity.setCanCreate(request.canCreate());
        entity.setCanUpdate(request.canUpdate());
        entity.setCanDelete(request.canDelete());
        entity.setCanApprove(request.canApprove());
        entity.setCanExport(request.canExport());
    }

    private String moduleAuditDetail(StaffModulePermission permission) {
        return "module=" + permission.getModuleCode()
                + ", read=" + permission.isCanRead()
                + ", create=" + permission.isCanCreate()
                + ", update=" + permission.isCanUpdate()
                + ", delete=" + permission.isCanDelete()
                + ", approve=" + permission.isCanApprove()
                + ", export=" + permission.isCanExport();
    }

    /**
     * Synchronize only the fine-grained authority set after module CRUD. Roles and
     * identity remain untouched. Auth Service revokes active sessions when the set
     * changes so the next login receives the new JWT authorities.
     */
    private void synchronizeAuthoritiesAfterModuleMutation(
            Staff staff, StaffApplicationAccess access, UUID actorId) {
        if (access == null || access.getAuthUserId() == null) return;

        if (!authClient.enabled()) {
            access.setAccessStatus(PortalAccessStatus.PENDING_PROVISIONING);
            access.setLastProvisioningError(
                    "Module access changed locally, but Auth Service integration is disabled; authority synchronization is pending.");
            access.setUpdatedBy(actorId);
            accessRepository.save(access);
            return;
        }

        try {
            authClient.replaceAuthorities(staff.getId(), authorities(staff.getId()));
            access.setLastAccessSyncAt(Instant.now());
            access.setLastProvisioningError(null);
            access.setUpdatedBy(actorId);
            accessRepository.save(access);
        } catch (RuntimeException ex) {
            access.setAccessStatus(PortalAccessStatus.PENDING_PROVISIONING);
            access.setLastAccessSyncAt(Instant.now());
            access.setLastProvisioningError(
                    "Module access changed locally, but Auth authority synchronization failed: " + safeError(ex));
            access.setUpdatedBy(actorId);
            accessRepository.save(access);
            log.warn("Staff module authority sync failed staffId={} errorType={}",
                    staff.getId(), ex.getClass().getSimpleName());
        }
    }

    private void validateAccessRequest(Staff staff, StaffAccessRequest request) {
        if ((request.webAccessEnabled() || request.mobileAccessEnabled()) && normalizedRoles(request.roleCodes()).isEmpty()) {
            throw new InvalidRequestException("At least one role is required when web or mobile access is enabled");
        }
        if ((request.webAccessEnabled() || request.mobileAccessEnabled()) && request.modulePermissions().isEmpty()) {
            throw new InvalidRequestException("At least one module permission is required when access is enabled");
        }
        if (request.invitationChannel() == InvitationChannel.EMAIL && blank(staff.getWorkEmail())) {
            throw new InvalidRequestException("Work email is required for email invitation");
        }
        if (request.invitationChannel() == InvitationChannel.SMS && blank(staff.getMobile())) {
            throw new InvalidRequestException("Mobile is required for SMS invitation");
        }
        if (request.invitationChannel() == InvitationChannel.EMAIL_AND_SMS && (blank(staff.getWorkEmail()) || blank(staff.getMobile()))) {
            throw new InvalidRequestException("Work email and mobile are required for email + SMS invitation");
        }
        normalizedRoles(request.roleCodes());
    }

    private List<String> normalizedRoles(Set<String> roleCodes) {
        LinkedHashSet<String> normalized = new LinkedHashSet<>();
        for (String role : roleCodes) {
            if (role == null || role.isBlank()) continue;
            String value = role.trim().toUpperCase(Locale.ROOT);
            if (!value.matches("[A-Z0-9_]{2,100}")) throw new InvalidRequestException("One of the selected roles is not valid.");
            if (value.equals("PRIME_SUPER_ADMIN") || value.equals("PLATFORM_ADMIN") || value.equals("TENANT_ADMIN")) {
                throw new ForbiddenOperationException("Platform and tenant administrator roles cannot be assigned through Staff access management");
            }
            normalized.add(value);
        }
        return List.copyOf(normalized);
    }

    private List<String> roles(UUID staffId) {
        return roleRepository.findAllByStaffIdOrderByPrimaryRoleDescRoleCodeAsc(staffId).stream()
                .map(StaffAccessRole::getRoleCode)
                .toList();
    }

    private List<String> authorities(UUID staffId) {
        LinkedHashSet<String> values = new LinkedHashSet<>();
        permissionRepository.findAllByStaffIdOrderByModuleCodeAsc(staffId).forEach(p ->
                values.addAll(templates.permission(
                        p.getModuleCode(), p.isCanRead(), p.isCanCreate(), p.isCanUpdate(), p.isCanDelete(), p.isCanApprove(), p.isCanExport()
                ).authorities())
        );
        return List.copyOf(values);
    }

    private Staff requiredStaff(UUID staffId) {
        return staffRepository.findByIdAndDeletedFalse(staffId)
                .orElseThrow(() -> new ResourceNotFoundException("Staff member not found"));
    }

    private void requireAccessRead(CurrentActor actor, Staff staff) {
        guard.requireRead(actor, staff);
        if (!actor.primeSuperAdmin() && !actor.hasAny(
                "administration.staff.access.read", "administration.access.read",
                "administration.read", "administration.view", "administration.staff.read",
                "administration.access.manage", "administration.staff.access.manage",
                "administration.manage", "hospital.internal.manage")) {
            throw new ForbiddenOperationException("Staff access read authority is required");
        }
    }

    private void requireAccessCreate(CurrentActor actor, Staff staff) {
        requireAccessAction(actor, staff, "create");
    }

    private void requireAccessUpdate(CurrentActor actor, Staff staff) {
        requireAccessAction(actor, staff, "update");
    }

    private void requireAccessDelete(CurrentActor actor, Staff staff) {
        requireAccessAction(actor, staff, "delete");
    }

    private void requireAccessAction(CurrentActor actor, Staff staff, String action) {
        guard.requireRead(actor, staff);
        if (!actor.primeSuperAdmin() && !actor.hasAny(
                "administration.staff.access." + action,
                "administration.access." + action,
                "administration.access.manage",
                "administration.staff.access.manage",
                "administration.manage",
                "hospital.internal.manage")) {
            throw new ForbiddenOperationException(
                    "Staff access " + action + " authority is required");
        }
    }

    private void requireAccessManage(CurrentActor actor, Staff staff) {
        guard.requireRead(actor, staff);
        if (!actor.primeSuperAdmin() && !actor.hasAny(
                "administration.access.manage",
                "administration.staff.access.manage",
                "administration.manage",
                "hospital.internal.manage"
        )) {
            throw new ForbiddenOperationException("Staff portal/mobile access management authority is required");
        }
    }

    private void requireTemplateRead(CurrentActor actor) {
        if (!actor.primeSuperAdmin() && !actor.hasAny(
                "administration.read", "administration.view", "administration.staff.read",
                "administration.access.manage", "administration.manage", "hospital.read", "hospital.internal.manage"
        )) {
            throw new ForbiddenOperationException("Administration read authority is required");
        }
    }

    private InvitationChannel invitationChannel(Staff staff) {
        if (!blank(staff.getWorkEmail()) && !blank(staff.getMobile())) return InvitationChannel.EMAIL_AND_SMS;
        if (!blank(staff.getWorkEmail())) return InvitationChannel.EMAIL;
        if (!blank(staff.getMobile())) return InvitationChannel.SMS;
        return InvitationChannel.NONE;
    }

    private PortalAccessStatus resolveRemoteStatus(String status, boolean invitationRequested) {
        if (status == null || status.isBlank()) return invitationRequested ? PortalAccessStatus.INVITATION_PENDING : PortalAccessStatus.PENDING_ACTIVATION;
        try { return PortalAccessStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)); }
        catch (IllegalArgumentException ignored) { return invitationRequested ? PortalAccessStatus.INVITATION_PENDING : PortalAccessStatus.PENDING_ACTIVATION; }
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static final java.util.regex.Pattern DETAIL =
            java.util.regex.Pattern.compile("\"detail\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"");

    /**
     * Turns a failure from the sign-in service into a message an administrator can act on.
     * Raw upstream bodies (status lines, JSON) are never stored.
     */
    static String friendlyProvisioningError(RuntimeException ex) {
        if (ex instanceof org.springframework.web.client.RestClientResponseException rce) {
            String body = rce.getResponseBodyAsString();
            java.util.regex.Matcher m = DETAIL.matcher(body == null ? "" : body);
            if (m.find()) {
                String detail = m.group(1).replace("\\\"", "\"").trim();
                if (!detail.isEmpty()) return truncate("Sign-in account was not created: " + detail);
            }
            int status = rce.getStatusCode().value();
            if (status == 409) return "Sign-in account was not created: the username, email or mobile number is already used by another account.";
            if (status == 401 || status == 403) return "Sign-in account was not created: the sign-in service refused this request. Check the internal service token configuration.";
            if (status >= 500) return "Sign-in account was not created: the sign-in service had a problem. Try again in a few minutes.";
            return "Sign-in account was not created: the sign-in service rejected the request (HTTP " + status + ").";
        }
        if (ex instanceof org.springframework.web.client.ResourceAccessException) {
            return "Sign-in account was not created: the sign-in service could not be reached. Try again when it is running.";
        }
        return "Sign-in account was not created because of an unexpected error. Try again, and contact support if it keeps happening.";
    }

    private static String truncate(String s) {
        return s.length() > 900 ? s.substring(0, 900) : s;
    }

    private String safeError(RuntimeException ex) {
        if (ex instanceof org.springframework.web.client.RestClientException) return friendlyProvisioningError(ex);
        String message = ex.getMessage();
        if (message == null || message.isBlank()) return ex.getClass().getSimpleName();
        String compact = message.replaceAll("[\\r\\n]+", " ").trim();
        return compact.length() > 900 ? compact.substring(0, 900) : compact;
    }
}
