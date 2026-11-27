package com.tattvamedha.moms.auth.service.impl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.dto.request.ReplaceStaffAuthoritiesRequest;
import com.tattvamedha.moms.auth.dto.request.StaffAuthorityGrantRequest;
import com.tattvamedha.moms.auth.entity.StaffAuthorityGrant;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventSeverity;
import com.tattvamedha.moms.auth.entity.enums.SecurityEventType;
import com.tattvamedha.moms.auth.entity.enums.UserType;
import com.tattvamedha.moms.auth.exception.StaffProvisioningValidationException;
import com.tattvamedha.moms.auth.repository.StaffAuthorityGrantRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.security.ClientRequestMetadata;
import com.tattvamedha.moms.auth.service.SecurityEventService;
import com.tattvamedha.moms.auth.service.TokenSessionService;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StaffAuthorityGrantServiceImplTest {

    @Mock UserAccountRepository users;
    @Mock StaffAuthorityGrantRepository grants;
    @Mock TokenSessionService sessions;
    @Mock SecurityEventService events;

    StaffAuthorityGrantServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new StaffAuthorityGrantServiceImpl(users, grants, sessions, events);
    }

    @Test
    void createAuthorityRevokesExistingSessions() {
        UUID staffId = UUID.randomUUID();
        UserAccount user = staffUser(staffId);
        when(users.findByStaffId(staffId)).thenReturn(Optional.of(user));
        when(grants.existsByUserAccountIdAndAuthorityCode(user.getId(), "department.read"))
                .thenReturn(false);
        when(grants.saveAndFlush(any(StaffAuthorityGrant.class))).thenAnswer(invocation -> {
            StaffAuthorityGrant grant = invocation.getArgument(0);
            grant.setId(UUID.randomUUID());
            return grant;
        });

        var response = service.create(
                staffId, new StaffAuthorityGrantRequest("Department.Read"), metadata());

        assertEquals("department.read", response.authorityCode());
        verify(sessions).revokeAllForUser(
                eq(user.getId()), contains("changed staff module access"), any());
        verify(events).record(
                eq(user.getId()), eq(SecurityEventType.STAFF_AUTHORITY_GRANTED),
                eq(SecurityEventSeverity.WARNING), contains("department.read"), any());
    }

    @Test
    void replaceCanRemoveAllModuleAuthorities() {
        UUID staffId = UUID.randomUUID();
        UserAccount user = staffUser(staffId);
        StaffAuthorityGrant grant = new StaffAuthorityGrant();
        grant.setId(UUID.randomUUID());
        grant.setUserAccountId(user.getId());
        grant.setAuthorityCode("department.delete");
        when(users.findByStaffId(staffId)).thenReturn(Optional.of(user));
        when(grants.findAllByUserAccountId(user.getId())).thenReturn(List.of(grant));
        when(grants.findAllByUserAccountIdOrderByAuthorityCodeAsc(user.getId()))
                .thenReturn(List.of());

        var result = service.replace(
                staffId, new ReplaceStaffAuthoritiesRequest(List.of()), metadata());

        assertEquals(0, result.size());
        verify(grants).deleteAllInBatch(any(Iterable.class));
        verify(sessions).revokeAllForUser(eq(user.getId()), any(String.class), any());
    }

    @Test
    void controlPlaneAuthorityIsRejected() {
        UUID staffId = UUID.randomUUID();
        when(users.findByStaffId(staffId)).thenReturn(Optional.of(staffUser(staffId)));

        var error = assertThrows(StaffProvisioningValidationException.class, () ->
                service.create(staffId, new StaffAuthorityGrantRequest("auth.role.assign"), metadata()));

        assertEquals("STAFF_AUTHORITY_NOT_GRANTABLE", error.getCode());
    }

    private UserAccount staffUser(UUID staffId) {
        UserAccount user = new UserAccount();
        user.setId(UUID.randomUUID());
        user.setStaffId(staffId);
        user.setUserType(UserType.STAFF);
        user.setAdministrationManaged(true);
        user.setAccountStatus(AccountStatus.ACTIVE);
        return user;
    }

    private ClientRequestMetadata metadata() {
        return new ClientRequestMetadata(
                "127.0.0.1", null, null, "JUnit", UUID.randomUUID().toString());
    }
}
