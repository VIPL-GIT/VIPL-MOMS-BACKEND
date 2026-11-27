package com.tattvamedha.moms.administration.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.administration.dto.request.ProvisionStaffAccessRequest;
import com.tattvamedha.moms.administration.entity.Staff;
import com.tattvamedha.moms.administration.entity.StaffApplicationAccess;
import com.tattvamedha.moms.administration.entity.enums.PortalAccessStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffStatus;
import com.tattvamedha.moms.administration.entity.enums.StaffType;
import com.tattvamedha.moms.administration.exception.InvalidRequestException;
import com.tattvamedha.moms.administration.integration.auth.AuthProvisioningClient;
import com.tattvamedha.moms.administration.repository.StaffAccessRoleRepository;
import com.tattvamedha.moms.administration.repository.StaffApplicationAccessRepository;
import com.tattvamedha.moms.administration.repository.StaffModulePermissionRepository;
import com.tattvamedha.moms.administration.repository.StaffRepository;
import com.tattvamedha.moms.administration.security.CurrentActor;
import com.tattvamedha.moms.administration.security.StaffAccessGuard;
import com.tattvamedha.moms.administration.service.StaffAccessTemplateCatalog;
import com.tattvamedha.moms.administration.service.StaffAuditService;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

/** Phase 14: provisioning must explain a missing contact up front and never store raw upstream bodies. */
@ExtendWith(MockitoExtension.class)
class StaffAccessProvisioningTest {

    @Mock StaffRepository staffRepository;
    @Mock StaffApplicationAccessRepository accessRepository;
    @Mock StaffAccessRoleRepository roleRepository;
    @Mock StaffModulePermissionRepository permissionRepository;
    @Mock StaffAccessGuard guard;
    @Mock StaffAuditService auditService;
    @Mock AuthProvisioningClient authClient;

    @Test
    void provisioningWithoutWorkEmailOrMobileIsRejectedBeforeCallingSignIn() {
        StaffAccessServiceImpl service = new StaffAccessServiceImpl(staffRepository, accessRepository, roleRepository,
                permissionRepository, new StaffAccessTemplateCatalog(), guard, auditService, authClient);
        Staff staff = new Staff();
        staff.setId(UUID.randomUUID());
        staff.setTenantId(UUID.randomUUID());
        staff.setPrimaryHospitalId(UUID.randomUUID());
        staff.setStaffType(StaffType.DOCTOR);
        staff.setStatus(StaffStatus.ACTIVE);
        staff.setDisplayName("Test Doctor");
        StaffApplicationAccess access = new StaffApplicationAccess();
        access.setStaffId(staff.getId());
        access.setWebAccessEnabled(true);
        access.setAccessStatus(PortalAccessStatus.NOT_PROVISIONED);
        when(staffRepository.findByIdAndDeletedFalse(staff.getId())).thenReturn(Optional.of(staff));
        when(accessRepository.findByStaffId(staff.getId())).thenReturn(Optional.of(access));
        CurrentActor actor = new CurrentActor(UUID.randomUUID(), null, null, staff.getTenantId(),
                staff.getPrimaryHospitalId(), true, Set.of());

        assertThatThrownBy(() -> service.provision(staff.getId(), new ProvisionStaffAccessRequest(false), actor))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("work email or mobile number");
        verify(authClient, never()).provision(any());
        verify(accessRepository, never()).save(any());
    }

    @Test
    void upstreamProblemDetailIsReducedToItsReadableDetail() {
        String body = "{\"detail\":\"Staff provisioning requires a work email or mobile number\",\"code\":\"STAFF_CONTACT_REQUIRED\",\"field\":\"workEmail\"}";
        HttpClientErrorException ex = HttpClientErrorException.create(HttpStatus.BAD_REQUEST, "Bad Request",
                new HttpHeaders(), body.getBytes(StandardCharsets.UTF_8), StandardCharsets.UTF_8);

        String message = StaffAccessServiceImpl.friendlyProvisioningError(ex);

        assertThat(message).isEqualTo("Sign-in account was not created: Staff provisioning requires a work email or mobile number");
        assertThat(message).doesNotContain("{", "400", "STAFF_CONTACT_REQUIRED");
    }

    @Test
    void conflictAndUnreachableServiceGetPlainMessages() {
        HttpClientErrorException conflict = HttpClientErrorException.create(HttpStatus.CONFLICT, "Conflict",
                new HttpHeaders(), new byte[0], StandardCharsets.UTF_8);
        assertThat(StaffAccessServiceImpl.friendlyProvisioningError(conflict)).contains("already used by another account");
        assertThat(StaffAccessServiceImpl.friendlyProvisioningError(new ResourceAccessException("Connection refused: localhost/127.0.0.1:8081")))
                .contains("could not be reached").doesNotContain("127.0.0.1");
    }
}
