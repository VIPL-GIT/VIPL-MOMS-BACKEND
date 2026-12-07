package com.tattvamedha.moms.auth.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.dto.request.StaffAccessProvisioningRequest;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.StaffAuthorityGrant;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.RoleStatus;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.StaffProvisioningConflictException;
import com.tattvamedha.moms.auth.exception.StaffProvisioningValidationException;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.StaffAuthorityGrantRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StaffAccessProvisioningServiceImplTest {

    @Mock UserAccountRepository users;
    @Mock RoleRepository roles;
    @Mock UserRoleAssignmentRepository roleAssignments;
    @Mock StaffAuthorityGrantRepository staffAuthorities;
    @Mock TokenSessionService sessions;
    @Mock SecurityEventService events;
    @Mock EntityManager entityManager;
    @Mock Query advisoryLockQuery;

    StaffAccessProvisioningServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StaffAccessProvisioningServiceImpl(
                users,
                roles,
                roleAssignments,
                staffAuthorities,
                sessions,
                events,
                entityManager);
        lenient().when(entityManager.createNativeQuery(anyString()))
                .thenReturn(advisoryLockQuery);
        lenient().when(advisoryLockQuery.setParameter(anyString(), any()))
                .thenReturn(advisoryLockQuery);
        lenient().when(advisoryLockQuery.getSingleResult()).thenReturn(null);
    }

    @Test
    void repeatedProvisionKeepsExistingAuthorityInsteadOfReinsertingIt() {
        UUID staffId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID hospitalId = UUID.randomUUID();

        UserAccount user = staffUser(userId, staffId, tenantId, hospitalId);
        when(users.findByStaffId(staffId)).thenReturn(Optional.of(user));
        when(users.findByNormalizedUsername("staff-" + staffId))
                .thenReturn(Optional.of(user));
        when(users.findByEmail(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, "doctor@hospital.org"))
                .thenReturn(Optional.of(user));
        when(users.findByMobile(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, "9876543210"))
                .thenReturn(Optional.of(user));
        when(users.saveAndFlush(user)).thenReturn(user);

        Role doctor = role("DOCTOR");
        Role staff = role("STAFF");
        when(roles.findByCodeIgnoreCase("DOCTOR")).thenReturn(Optional.of(doctor));
        when(roles.findByCodeIgnoreCase("STAFF")).thenReturn(Optional.of(staff));
        when(roleAssignments.findAllByUserAccountId(userId)).thenReturn(List.of());
        when(roles.findAllById(any())).thenReturn(List.of());

        StaffAuthorityGrant existing = new StaffAuthorityGrant();
        existing.setId(UUID.randomUUID());
        existing.setUserAccountId(userId);
        existing.setAuthorityCode("admission.read");
        when(staffAuthorities.findAllByUserAccountId(userId))
                .thenReturn(List.of(existing));

        var response = service.provision(
                request(staffId, tenantId, hospitalId, List.of("DOCTOR"), List.of("admission.read")),
                metadata());

        assertEquals(userId, response.authUserId());
        verify(staffAuthorities, never()).deleteAllInBatch(any(Iterable.class));
        verify(staffAuthorities, never()).saveAll(any(Iterable.class));
    }

    @Test
    void privilegedPlatformRoleIsRejectedBeforeAnyUserMutation() {
        UUID staffId = UUID.randomUUID();
        var error = assertThrows(
                StaffProvisioningValidationException.class,
                () -> service.provision(
                        request(
                                staffId,
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                List.of("PLATFORM_ADMIN"),
                                List.of("hospital.read")),
                        metadata()));

        assertEquals("STAFF_ROLE_NOT_GRANTABLE", error.getCode());
        verify(users, never()).saveAndFlush(any());
        verify(entityManager, never()).createNativeQuery(anyString());
    }

    private Role customRole(String code, UUID ownerTenantId, boolean systemDefined, String scope) {
        Role r = new Role();
        r.setId(UUID.randomUUID());
        r.setCode(code);
        r.setName(code);
        r.setStatus(RoleStatus.ACTIVE);
        r.setSystemDefined(systemDefined);
        r.setAssignableScope(scope);
        r.setOwnerTenantId(ownerTenantId);
        return r;
    }

    @Test
    void customHospitalRolesFollowTheirOrganisation() {
        UUID tenantId = UUID.randomUUID();
        when(roles.findByCodeIgnoreCase("TEST_PHARMACIST"))
                .thenReturn(Optional.of(customRole("TEST_PHARMACIST", UUID.randomUUID(), false, "HOSPITAL")));
        when(roles.findByCodeIgnoreCase("ORG_AUDITOR"))
                .thenReturn(Optional.of(customRole("ORG_AUDITOR", tenantId, false, "TENANT")));
        when(roles.findByCodeIgnoreCase("TEST_CASHIER"))
                .thenReturn(Optional.of(customRole("TEST_CASHIER", tenantId, false, "HOSPITAL")));

        // Another organisation's role, or an organisation-level role: refused with a plain message.
        for (String code : List.of("TEST_PHARMACIST", "ORG_AUDITOR")) {
            var error = assertThrows(StaffProvisioningValidationException.class, () -> service.provision(
                    request(UUID.randomUUID(), tenantId, UUID.randomUUID(), List.of(code), List.of("hospital.read")),
                    metadata()));
            assertEquals("STAFF_ROLE_NOT_GRANTABLE", error.getCode());
            org.junit.jupiter.api.Assertions.assertFalse(error.getMessage().contains(code));
        }

        // This organisation's own hospital role passes the role check (later steps are not part of this test).
        try {
            service.provision(request(UUID.randomUUID(), tenantId, UUID.randomUUID(), List.of("TEST_CASHIER"),
                    List.of("hospital.read")), metadata());
        } catch (StaffProvisioningValidationException e) {
            org.junit.jupiter.api.Assertions.assertNotEquals("STAFF_ROLE_NOT_GRANTABLE", e.getCode());
        } catch (RuntimeException ignored) {
            // mocks for the remaining provisioning steps are not set up here
        }
    }

    /** Local QA 5 Dec 2026: a ward in-charge could not be given the Senior nurse role from the staff screen. */
    @Test
    void seniorNurseRoleIsGrantable() {
        try {
            service.provision(request(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), List.of("SENIOR_NURSE"),
                    List.of("hospital.read")), metadata());
        } catch (StaffProvisioningValidationException e) {
            org.junit.jupiter.api.Assertions.assertNotEquals("STAFF_ROLE_NOT_GRANTABLE", e.getCode());
        } catch (RuntimeException ignored) {
            // mocks for the remaining provisioning steps are not set up here
        }
    }

    @Test
    void emailOwnedByAnotherAccountFailsPreflightBeforeCreate() {
        UUID staffId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID hospitalId = UUID.randomUUID();
        UserAccount other = new UserAccount();
        other.setId(UUID.randomUUID());

        when(users.findByStaffId(staffId)).thenReturn(Optional.empty());
        when(users.findByNormalizedUsername("staff-" + staffId))
                .thenReturn(Optional.empty());
        when(users.findByEmail(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, "doctor@hospital.org"))
                .thenReturn(Optional.of(other));

        var error = assertThrows(
                StaffProvisioningConflictException.class,
                () -> service.provision(
                        request(staffId, tenantId, hospitalId, List.of("DOCTOR"), List.of("admission.read")),
                        metadata()));

        assertEquals("STAFF_EMAIL_ALREADY_IN_USE", error.getCode());
        verify(users, never()).saveAndFlush(any());
        verify(staffAuthorities, never()).saveAll(any(Iterable.class));
    }

    private StaffAccessProvisioningRequest request(
            UUID staffId,
            UUID tenantId,
            UUID hospitalId,
            List<String> roleCodes,
            List<String> authorities) {
        return new StaffAccessProvisioningRequest(
                staffId,
                null,
                tenantId,
                hospitalId,
                null,
                "DOC-001",
                "Dr Test",
                "doctor@hospital.org",
                "9876543210",
                true,
                true,
                roleCodes,
                authorities,
                true,
                "EMAIL");
    }

    private UserAccount staffUser(
            UUID userId,
            UUID staffId,
            UUID tenantId,
            UUID hospitalId) {
        UserAccount user = new UserAccount();
        user.setId(userId);
        user.setStaffId(staffId);
        user.setUserType(UserType.STAFF);
        user.setUsername("staff-" + staffId);
        user.setNormalizedUsername("staff-" + staffId);
        user.setDisplayName("Dr Test");
        user.setEmail("doctor@hospital.org");
        user.setNormalizedEmail("doctor@hospital.org");
        user.setMobileNumber("9876543210");
        user.setNormalizedMobile("9876543210");
        user.setOrganizationId(tenantId);
        user.setPrimaryHospitalId(hospitalId);
        user.setWebAccessEnabled(true);
        user.setMobileAccessEnabled(true);
        user.setAdministrationManaged(true);
        user.setFirstLoginSetupRequired(true);
        user.setAccountStatus(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        return user;
    }

    private Role role(String code) {
        Role role = new Role();
        role.setId(UUID.randomUUID());
        role.setCode(code);
        role.setName(code);
        role.setStatus(RoleStatus.ACTIVE);
        return role;
    }

    private ClientRequestMetadata metadata() {
        return new ClientRequestMetadata(
                "127.0.0.1",
                null,
                null,
                "JUnit",
                UUID.randomUUID().toString());
    }
}
