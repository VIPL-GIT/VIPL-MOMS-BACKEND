package com.tattvamedha.moms.administration.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.administration.dto.request.ModulePermissionRequest;
import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.entity.StaffApplicationAccess;
import com.tattvamedha.moms.administration.entity.StaffModulePermission;
import com.tattvamedha.moms.administration.entity.enums.PortalAccessStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import com.tattvamedha.moms.administration.integration.auth.AuthProvisioningClient;
import com.tattvamedha.moms.administration.repository.StaffAccessRoleRepository;
import com.tattvamedha.moms.administration.repository.StaffApplicationAccessRepository;
import com.tattvamedha.moms.administration.repository.StaffModulePermissionRepository;
import com.tattvamedha.moms.administration.repository.StaffRepository;
import com.tattvamedha.moms.administration.security.CurrentActor;
import com.tattvamedha.moms.administration.security.StaffAccessGuard;
import com.tattvamedha.moms.administration.service.StaffAccessTemplateCatalog;
import com.tattvamedha.moms.administration.service.StaffAuditService;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StaffAccessServiceImplModuleCrudTest {

    @Mock StaffRepository staffRepository;
    @Mock StaffApplicationAccessRepository accessRepository;
    @Mock StaffAccessRoleRepository roleRepository;
    @Mock StaffModulePermissionRepository permissionRepository;
    @Mock StaffAccessGuard guard;
    @Mock StaffAuditService auditService;
    @Mock AuthProvisioningClient authClient;

    StaffAccessServiceImpl service;
    StaffAccessTemplateCatalog templates;

    @BeforeEach
    void setUp() {
        templates = new StaffAccessTemplateCatalog();
        service = new StaffAccessServiceImpl(
                staffRepository, accessRepository, roleRepository, permissionRepository,
                templates, guard, auditService, authClient);
    }

    @Test
    void createModulePermissionStoresCrudFlags() {
        Staff staff = staff();
        CurrentActor actor = actor(staff);
        when(staffRepository.findByIdAndDeletedFalse(staff.getId())).thenReturn(Optional.of(staff));
        when(permissionRepository.existsByStaffIdAndModuleCode(staff.getId(), "DEPARTMENTS"))
                .thenReturn(false);
        when(permissionRepository.saveAndFlush(any(StaffModulePermission.class))).thenAnswer(invocation -> {
            StaffModulePermission permission = invocation.getArgument(0);
            permission.setId(UUID.randomUUID());
            return permission;
        });
        when(accessRepository.findByStaffId(staff.getId())).thenReturn(Optional.empty());
        when(roleRepository.findAllByStaffIdOrderByPrimaryRoleDescRoleCodeAsc(staff.getId()))
                .thenReturn(List.of());
        when(permissionRepository.findAllByStaffIdOrderByModuleCodeAsc(staff.getId()))
                .thenReturn(List.of());

        service.createModulePermission(staff.getId(),
                new ModulePermissionRequest("DEPARTMENTS", true, true, true, true, false, false), actor);

        verify(permissionRepository).saveAndFlush(argThat(permission ->
                permission.isCanRead() && permission.isCanCreate()
                        && permission.isCanUpdate() && permission.isCanDelete()));
    }

    @Test
    void updateModulePermissionSynchronizesAuthoritiesToAuth() {
        Staff staff = staff();
        CurrentActor actor = actor(staff);
        StaffModulePermission permission = permission(staff.getId(), "DEPARTMENTS");
        StaffApplicationAccess access = provisionedAccess(staff.getId());

        when(staffRepository.findByIdAndDeletedFalse(staff.getId())).thenReturn(Optional.of(staff));
        when(permissionRepository.findByStaffIdAndModuleCode(staff.getId(), "DEPARTMENTS"))
                .thenReturn(Optional.of(permission));
        when(permissionRepository.saveAndFlush(permission)).thenReturn(permission);
        when(accessRepository.findByStaffId(staff.getId())).thenReturn(Optional.of(access));
        when(authClient.enabled()).thenReturn(true);
        when(permissionRepository.findAllByStaffIdOrderByModuleCodeAsc(staff.getId()))
                .thenReturn(List.of(permission));
        when(roleRepository.findAllByStaffIdOrderByPrimaryRoleDescRoleCodeAsc(staff.getId()))
                .thenReturn(List.of());

        service.updateModulePermission(staff.getId(), "DEPARTMENTS",
                new ModulePermissionRequest("DEPARTMENTS", true, false, true, true, false, false), actor);

        verify(authClient).replaceAuthorities(eq(staff.getId()), argThat(authorities ->
                authorities.contains("department.read")
                        && authorities.contains("department.update")
                        && authorities.contains("department.delete")
                        && !authorities.contains("department.create")));
        assertThat(access.getLastProvisioningError()).isNull();
    }

    @Test
    void deleteLastModuleSynchronizesEmptyAuthoritySet() {
        Staff staff = staff();
        CurrentActor actor = actor(staff);
        StaffModulePermission permission = permission(staff.getId(), "DEPARTMENTS");
        StaffApplicationAccess access = provisionedAccess(staff.getId());

        when(staffRepository.findByIdAndDeletedFalse(staff.getId())).thenReturn(Optional.of(staff));
        when(permissionRepository.findByStaffIdAndModuleCode(staff.getId(), "DEPARTMENTS"))
                .thenReturn(Optional.of(permission));
        when(accessRepository.findByStaffId(staff.getId())).thenReturn(Optional.of(access));
        when(authClient.enabled()).thenReturn(true);
        when(permissionRepository.findAllByStaffIdOrderByModuleCodeAsc(staff.getId()))
                .thenReturn(List.of());
        when(roleRepository.findAllByStaffIdOrderByPrimaryRoleDescRoleCodeAsc(staff.getId()))
                .thenReturn(List.of());

        service.deleteModulePermission(staff.getId(), "DEPARTMENTS", actor);

        verify(authClient).replaceAuthorities(eq(staff.getId()), eq(List.of()));
    }

    private Staff staff() {
        Staff staff = new Staff();
        staff.setId(UUID.randomUUID());
        staff.setTenantId(UUID.randomUUID());
        staff.setPrimaryHospitalId(UUID.randomUUID());
        staff.setStaffType(StaffType.DOCTOR);
        staff.setDisplayName("Dr Test");
        return staff;
    }

    private CurrentActor actor(Staff staff) {
        return new CurrentActor(
                UUID.randomUUID(), null, staff.getId(), staff.getTenantId(), staff.getPrimaryHospitalId(), true, Set.of());
    }

    private StaffModulePermission permission(UUID staffId, String moduleCode) {
        StaffModulePermission permission = new StaffModulePermission();
        permission.setId(UUID.randomUUID());
        permission.setStaffId(staffId);
        permission.setModuleCode(moduleCode);
        permission.setCanRead(true);
        permission.setCanUpdate(true);
        return permission;
    }

    private StaffApplicationAccess provisionedAccess(UUID staffId) {
        StaffApplicationAccess access = new StaffApplicationAccess();
        access.setId(UUID.randomUUID());
        access.setStaffId(staffId);
        access.setAuthUserId(UUID.randomUUID());
        access.setWebAccessEnabled(true);
        access.setAccessStatus(PortalAccessStatus.ACTIVE);
        return access;
    }
}
