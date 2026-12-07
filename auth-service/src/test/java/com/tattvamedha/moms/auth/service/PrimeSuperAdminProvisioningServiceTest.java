package com.tattvamedha.moms.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.tattvamedha.moms.auth.config.PrimeSuperAdminProperties;
import com.tattvamedha.moms.auth.entity.Role;
import com.tattvamedha.moms.auth.entity.UserAccount;
import com.tattvamedha.moms.auth.entity.UserRoleAssignment;
import com.tattvamedha.moms.auth.entity.enums.AccountStatus;
import com.tattvamedha.moms.auth.repository.RoleRepository;
import com.tattvamedha.moms.auth.repository.UserAccountRepository;
import com.tattvamedha.moms.auth.repository.UserRoleAssignmentRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PrimeSuperAdminProvisioningServiceTest {
    @Mock UserAccountRepository users;
    @Mock RoleRepository roles;
    @Mock UserRoleAssignmentRepository assignments;

    private PrimeSuperAdminProperties properties;
    private PrimeSuperAdminProvisioningService service;

    @BeforeEach
    void setUp() {
        properties = new PrimeSuperAdminProperties();
        properties.setUsername("prime.admin");
        properties.setDisplayName("MOMS Prime Administrator");
        properties.setEmail("prime.admin@moms.local");
        properties.setMobile("+919876543210");
        properties.setEmailVerified(true);
        properties.setMobileVerified(true);
        service = new PrimeSuperAdminProvisioningService(
                users,
                roles,
                assignments,
                properties);
    }

    @Test
    void leavesExistingPrimeAdministratorUnchanged() {
        UserAccount existing = new UserAccount();
        existing.setId(UUID.randomUUID());
        existing.setUsername("existing.prime");
        existing.setPrimeSuperAdmin(true);
        existing.setAccountStatus(AccountStatus.ACTIVE);
        existing.setFirstLoginSetupRequired(false);
        existing.setPasswordLoginEnabled(true);

        when(users.countByPrimeSuperAdminTrue()).thenReturn(1L);
        when(users.findByPrimeSuperAdminTrue()).thenReturn(Optional.of(existing));

        PrimeSuperAdminProvisioningResult result = service.ensurePrimeSuperAdmin();

        assertThat(result.created()).isFalse();
        assertThat(result.userId()).isEqualTo(existing.getId());
        assertThat(existing.getAccountStatus()).isEqualTo(AccountStatus.ACTIVE);
        verify(users, never()).save(any(UserAccount.class));
    }

    @Test
    void createsPrimeAdministratorInFirstLoginSetupState() {
        Role role = new Role();
        role.setId(UUID.randomUUID());
        role.setCode("PLATFORM_ADMIN");
        when(users.countByPrimeSuperAdminTrue()).thenReturn(0L);
        when(users.findByPrimeSuperAdminTrue()).thenReturn(Optional.empty());
        when(users.existsByNormalizedUsername("prime.admin")).thenReturn(false);
        when(users.emailTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, "prime.admin@moms.local")).thenReturn(false);
        when(users.mobileTaken(com.tattvamedha.moms.auth.entity.enums.AccountKind.WORKFORCE, "+919876543210")).thenReturn(false);
        when(users.save(any(UserAccount.class))).thenAnswer(invocation -> {
            UserAccount user = invocation.getArgument(0);
            user.setId(UUID.randomUUID());
            return user;
        });
        when(roles.findByCodeIgnoreCase("PLATFORM_ADMIN")).thenReturn(Optional.of(role));

        PrimeSuperAdminProvisioningResult result = service.ensurePrimeSuperAdmin();

        assertThat(result.created()).isTrue();
        ArgumentCaptor<UserAccount> userCaptor = ArgumentCaptor.forClass(UserAccount.class);
        verify(users).save(userCaptor.capture());
        UserAccount created = userCaptor.getValue();
        assertThat(created.getAccountStatus()).isEqualTo(AccountStatus.FIRST_LOGIN_SETUP_REQUIRED);
        assertThat(created.isFirstLoginSetupRequired()).isTrue();
        assertThat(created.isOtpLoginEnabled()).isTrue();
        assertThat(created.isPasswordLoginEnabled()).isFalse();
        assertThat(created.isPrimeSuperAdmin()).isTrue();
        verify(assignments).save(any(UserRoleAssignment.class));
    }

    @Test
    void rejectsDatabaseWithMoreThanOnePrimeAdministrator() {
        when(users.countByPrimeSuperAdminTrue()).thenReturn(2L);

        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> service.ensurePrimeSuperAdmin())
                .isInstanceOf(com.tattvamedha.moms.auth.exception.SecurityConfigurationException.class);
    }

    @Test
    void disabledBootstrapDoesNotCreateAnAccount() {
        properties.setEnabled(false);
        when(users.countByPrimeSuperAdminTrue()).thenReturn(0L);
        when(users.findByPrimeSuperAdminTrue()).thenReturn(Optional.empty());

        PrimeSuperAdminProvisioningResult result = service.ensurePrimeSuperAdmin();

        assertThat(result.created()).isFalse();
        assertThat(result.userId()).isNull();
        verify(users, never()).save(any(UserAccount.class));
    }
}
